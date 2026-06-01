package com.idda.mvp.data

import android.content.Context
import com.idda.mvp.model.ActionType

class MetricsStore(context: Context) {
    private val prefs = context.getSharedPreferences("idda_mvp", Context.MODE_PRIVATE)

    fun isOnboarded(): Boolean = prefs.getBoolean(KEY_ONBOARDED, false)

    fun setOnboarded(actions: Set<ActionType>) {
        prefs.edit()
            .putBoolean(KEY_ONBOARDED, true)
            .putStringSet(KEY_SELECTED_ACTIONS, actions.map { it.name }.toSet())
            .apply()
    }

    fun selectedActions(): List<ActionType> {
        val saved = prefs.getStringSet(KEY_SELECTED_ACTIONS, emptySet()).orEmpty()
        return ActionType.entries.filter { it.name in saved }.ifEmpty { ActionType.entries }
    }

    fun recordReservation(action: ActionType) {
        increment("reservations")
        increment("action_${action.name}_selected")
    }

    fun recordAuthSuccess() = increment("auth_success")

    fun recordDelay() = increment("delays")

    private fun increment(key: String) {
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }

    private companion object {
        const val KEY_ONBOARDED = "onboarded"
        const val KEY_SELECTED_ACTIONS = "selected_actions"
    }
}
