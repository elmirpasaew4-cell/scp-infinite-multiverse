package com.scp.multiverse.scenarios

import android.content.Context
import com.scp.multiverse.engine.SandboxWorldEngine
import com.scp.multiverse.entities.AiDirective
import com.scp.multiverse.entities.DiplomacyRelation
import com.scp.multiverse.entities.PropKind
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.physics.PhysicsMaterial2D
import com.scp.multiverse.physics.Vec2
import org.json.JSONArray
import org.json.JSONObject

data class SavedCustomScenarioMeta(
    val id: String,
    val name: String,
    val entityCount: Int,
    val savedAtMs: Long
)

/**
 * Local JSON persistence allowing the player to save and reload their own custom sandbox battles.
 */
object CustomScenarioStorage {
    private const val PREFS_NAME = "scp_custom_scenarios_v1"
    private const val KEY_LIST = "scenario_list_json"

    fun listSaved(context: Context): List<SavedCustomScenarioMeta> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<SavedCustomScenarioMeta>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                out.add(
                    SavedCustomScenarioMeta(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        entityCount = obj.optInt("entityCount", 0),
                        savedAtMs = obj.optLong("savedAtMs", 0L)
                    )
                )
            }
            out.sortedByDescending { it.savedAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCurrent(context: Context, engine: SandboxWorldEngine, name: String): SavedCustomScenarioMeta {
        val id = "custom_${System.currentTimeMillis()}"
        val root = JSONObject()
        synchronized(engine.worldLock) {
            root.put("name", name)
            root.put("baseScenario", engine.currentScenario.name)
            root.put("gravity", engine.gravityMultiplier.toDouble())
            root.put("randomEvents", engine.randomEventsEnabled)

            val entArr = JSONArray()
            for (e in engine.entities) {
                if (!e.alive) continue
                entArr.put(JSONObject().apply {
                    put("defId", e.def.id)
                    put("x", e.body.position.x.toDouble())
                    put("y", e.body.position.y.toDouble())
                    put("team", e.team.name)
                    put("directive", e.aiDirective.name)
                    put("scale", e.scale.toDouble())
                    put("maxHp", e.maxHp.toDouble())
                    put("dmgMult", e.damageMultiplier.toDouble())
                    put("spdMult", e.speedMultiplier.toDouble())
                    put("material", e.body.material.name)
                })
            }
            root.put("entities", entArr)

            val propArr = JSONArray()
            for (p in engine.props) {
                if (!p.alive) continue
                propArr.put(JSONObject().apply {
                    put("kind", p.kind.name)
                    put("x", p.body.position.x.toDouble())
                    put("y", p.body.position.y.toDouble())
                })
            }
            root.put("props", propArr)

            val dipObj = JSONObject()
            for (a in TeamId.entries) {
                for (b in TeamId.entries) {
                    dipObj.put("${a.name}|${b.name}", engine.diplomacy.getRelation(a, b).name)
                }
            }
            root.put("diplomacy", dipObj)
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = root.getJSONArray("entities").length()
        val meta = SavedCustomScenarioMeta(id, name, count, System.currentTimeMillis())

        val existing = listSaved(context).filter { it.id != id } + meta
        val metaArr = JSONArray()
        for (m in existing.takeLast(20)) {
            metaArr.put(JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                put("entityCount", m.entityCount)
                put("savedAtMs", m.savedAtMs)
            })
        }
        prefs.edit()
            .putString("data_$id", root.toString())
            .putString(KEY_LIST, metaArr.toString())
            .apply()
        return meta
    }

    fun loadCustom(context: Context, engine: SandboxWorldEngine, id: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("data_$id", null) ?: return false
        return try {
            val root = JSONObject(raw)
            synchronized(engine.worldLock) {
                val baseName = root.optString("baseScenario", ScenarioId.EMPTY_SANDBOX.name)
                val baseScenario = runCatching { ScenarioId.valueOf(baseName) }.getOrDefault(ScenarioId.EMPTY_SANDBOX)
                ScenarioLibrary.loadScenario(engine, baseScenario)
                engine.clearAllEntitiesAndProps()
                engine.setGravityMultiplier(root.optDouble("gravity", 1.0).toFloat())
                engine.randomEventsEnabled = root.optBoolean("randomEvents", false)

                val dipObj = root.optJSONObject("diplomacy")
                if (dipObj != null) {
                    for (a in TeamId.entries) {
                        for (b in TeamId.entries) {
                            val relName = dipObj.optString("${a.name}|${b.name}", "")
                            if (relName.isNotEmpty()) {
                                runCatching { DiplomacyRelation.valueOf(relName) }.getOrNull()?.let {
                                    engine.diplomacy.setRelation(a, b, it)
                                }
                            }
                        }
                    }
                }

                val props = root.optJSONArray("props")
                if (props != null) {
                    for (i in 0 until props.length()) {
                        val po = props.getJSONObject(i)
                        val kind = runCatching { PropKind.valueOf(po.getString("kind")) }.getOrNull() ?: continue
                        engine.spawnProp(kind, Vec2(po.getDouble("x").toFloat(), po.getDouble("y").toFloat()))
                    }
                }

                val ents = root.optJSONArray("entities")
                if (ents != null) {
                    for (i in 0 until ents.length()) {
                        val eo = ents.getJSONObject(i)
                        val team = runCatching { TeamId.valueOf(eo.getString("team")) }.getOrDefault(TeamId.SCP_ANOMALIES)
                        val dir = runCatching { AiDirective.valueOf(eo.optString("directive", "AUTO")) }.getOrDefault(AiDirective.AUTO)
                        val scale = eo.optDouble("scale", 1.0).toFloat()
                        val e = engine.spawnScp(
                            eo.getString("defId"),
                            Vec2(eo.getDouble("x").toFloat(), eo.getDouble("y").toFloat()),
                            team, scale, dir
                        )
                        e.maxHp = eo.optDouble("maxHp", e.def.maxHp.toDouble()).toFloat()
                        e.hp = e.maxHp
                        e.damageMultiplier = eo.optDouble("dmgMult", 1.0).toFloat()
                        e.speedMultiplier = eo.optDouble("spdMult", 1.0).toFloat()
                        runCatching { PhysicsMaterial2D.valueOf(eo.optString("material", e.def.material.name)) }
                            .getOrNull()?.let { e.applyMaterial(it) }
                    }
                }
                engine.captureInitialSnapshot()
                engine.showBanner("Загружен сценарий: ${root.optString("name", "Custom")}", 2.6f)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun deleteCustom(context: Context, id: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val remaining = listSaved(context).filter { it.id != id }
        val metaArr = JSONArray()
        for (m in remaining) {
            metaArr.put(JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                put("entityCount", m.entityCount)
                put("savedAtMs", m.savedAtMs)
            })
        }
        prefs.edit().remove("data_$id").putString(KEY_LIST, metaArr.toString()).apply()
    }
}
