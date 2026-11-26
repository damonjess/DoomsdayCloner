package com.custom.doomsdaycloner

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class ShortcutLaunchActivity : ComponentActivity() {

    companion object {
        const val EXTRA_USER_ID = "extra_user_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val userId = intent.getIntExtra(EXTRA_USER_ID, -1)
        if (userId !in 0 until AccountManager.SLOT_COUNT) {
            finish()
            return
        }

        if (!AccountManager.isBaseGameInstalled(this)) {
            Toast.makeText(this, "Install Doomsday: Last Survivors first", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val slotName = AccountManager.getSlotName(this, userId)
        Toast.makeText(this, "Launching $slotName...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            val result = AccountManager.setupAndLaunch(userId)
            result.onFailure { err ->
                Toast.makeText(
                    this@ShortcutLaunchActivity,
                    err.message ?: "Launch failed",
                    Toast.LENGTH_LONG
                ).show()
            }
            finish()
        }
    }
}
