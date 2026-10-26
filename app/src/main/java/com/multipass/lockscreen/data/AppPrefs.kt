package com.multipass.lockscreen.data

import android.content.Context
import android.content.SharedPreferences

/** Simple app settings (non-secret). */
class AppPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("multipass_prefs", Context.MODE_PRIVATE)

    var biometricsEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIO, false)
        set(v) = prefs.edit().putBoolean(KEY_BIO, v).apply()

    /** True once the user has added at least one password and accepted activation steps. */
    var setupComplete: Boolean
        get() = prefs.getBoolean(KEY_SETUP_DONE, false)
        set(v) = prefs.edit().putBoolean(KEY_SETUP_DONE, v).apply()

    /** Ordered unlock stages (JSON). Defaults to the 4-stage vision plan. */
    var stagePlanJson: String
        get() = prefs.getString(KEY_PLAN, null) ?: defaultPlanJson
        set(v) = prefs.edit().putString(KEY_PLAN, v).apply()

    /** Intruder photo trap on/off. */
    var intruderTrapEnabled: Boolean
        get() = prefs.getBoolean(KEY_INTRUDER, true)
        set(v) = prefs.edit().putBoolean(KEY_INTRUDER, v).apply()

    /** Session lock flag: when the app backgrounds we re-lock. */
    var locked: Boolean
        get() = prefs.getBoolean(KEY_LOCKED, true)
        set(v) = prefs.edit().putBoolean(KEY_LOCKED, v).apply()

    companion object {
        private const val KEY_BIO = "biometrics_enabled"
        private const val KEY_SETUP_DONE = "setup_complete"
        private const val KEY_LOCKED = "locked"
        private const val KEY_PLAN = "stage_plan"
        private const val KEY_INTRUDER = "intruder_trap"

        private val defaultPlanJson by lazy {
            org.json.JSONArray(
                com.multipass.lockscreen.stages.StagePlan.default().stages.map { s ->
                    org.json.JSONObject()
                        .put("id", s.id).put("type", s.type.name)
                        .put("label", s.label).put("refId", s.refId ?: "")
                }
            ).toString()
        }
    }
}

/** Load/save the StagePlan through AppPrefs. */
fun AppPrefs.loadStagePlan(): com.multipass.lockscreen.stages.StagePlan {
    val arr = org.json.JSONArray(stagePlanJson)
    val stages = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        com.multipass.lockscreen.stages.StageConfig(
            id = o.getString("id"),
            type = com.multipass.lockscreen.stages.StageType.valueOf(o.getString("type")),
            label = o.getString("label"),
            refId = o.optString("refId").ifBlank { null }
        )
    }
    return com.multipass.lockscreen.stages.StagePlan(stages)
}

fun AppPrefs.saveStagePlan(plan: com.multipass.lockscreen.stages.StagePlan) {
    val arr = org.json.JSONArray()
    plan.stages.forEach { s ->
        arr.put(
            org.json.JSONObject()
                .put("id", s.id).put("type", s.type.name)
                .put("label", s.label).put("refId", s.refId ?: "")
        )
    }
    stagePlanJson = arr.toString()
}
