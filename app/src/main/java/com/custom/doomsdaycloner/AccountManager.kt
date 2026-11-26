package com.custom.doomsdaycloner

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore

data class AccountSlot(
    val userId: Int,
    val name: String,
    val isCloned: Boolean
)

object AccountManager {
    // Global Play Store package name (use "com.igg.android.doomsdaylastsurvivorsvn" for VN edition)
    const val TARGET_PACKAGE = "com.igg.android.doomsdaylastsurvivors"
    private const val PREFS_NAME = "doomsday_slots_prefs"
    const val SLOT_COUNT = 5

    fun isBaseGameInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(TARGET_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun getSlotName(context: Context, userId: Int): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val defaultName = if (userId == 0) "Main Account" else "Farm Account $userId"
        return prefs.getString("slot_name_$userId", defaultName) ?: defaultName
    }

    fun saveSlotName(context: Context, userId: Int, newName: String) {
        val clean = newName.trim().ifEmpty { "Account ${userId + 1}" }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("slot_name_$userId", clean)
            .apply()
    }

    /**
     * True when the app may read the whole of shared storage. Required by the virtual
     * engine so a cloned game can open its shared asset files.
     */
    fun hasAllFilesAccess(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
    }

    /**
     * Opens the system "All files access" screen for this app.
     */
    fun requestAllFilesAccess(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val appSettings = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(appSettings)
        } catch (_: Exception) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun isSlotCloned(userId: Int): Boolean {
        return try {
            val installed = BlackBoxCore.get().getInstalledApplications(0, userId)
            installed.any { it.packageName == TARGET_PACKAGE }
        } catch (_: Exception) {
            false
        }
    }

    fun loadAllSlots(context: Context): List<AccountSlot> {
        return (0 until SLOT_COUNT).map { id ->
            AccountSlot(
                userId = id,
                name = getSlotName(context, id),
                isCloned = isSlotCloned(id)
            )
        }
    }

    /**
     * Clones Doomsday into the given userId sandbox if needed, then launches it.
     */
    suspend fun setupAndLaunch(userId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (!isSlotCloned(userId)) {
                val installResult = BlackBoxCore.get().installPackageAsUser(TARGET_PACKAGE, userId)
                // Note: Depending on your Bcore.aar build, this field is either .success or .isSuccess()
                if (!installResult.success) {
                    return@withContext Result.failure(
                        IllegalStateException(installResult.msg ?: "Failed to clone app into slot ${userId + 1}")
                    )
                }
            }
            val launched = BlackBoxCore.get().launchApk(TARGET_PACKAGE, userId)
            if (launched) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("Engine failed to launch slot ${userId + 1}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Re-syncs the cloned slot with the latest Play Store APK after a game update
     * without wiping your account login.
     */
    suspend fun updateClone(userId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val result = BlackBoxCore.get().installPackageAsUser(TARGET_PACKAGE, userId)
            if (result.success) Result.success(Unit)
            else Result.failure(IllegalStateException(result.msg ?: "Update failed"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Pins a direct 1-tap icon for this specific account onto the Android Home Screen.
     */
    fun pinSlotToHomeScreen(context: Context, slot: AccountSlot) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            Toast.makeText(context, "Your home launcher doesn't support pinned shortcuts", Toast.LENGTH_LONG).show()
            return
        }

        val launchIntent = Intent(context, ShortcutLaunchActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(ShortcutLaunchActivity.EXTRA_USER_ID, slot.userId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val badgedIcon = createBadgedIcon(context, slot.userId + 1)

        val shortcut = ShortcutInfoCompat.Builder(context, "doomsday_slot_${slot.userId}")
            .setShortLabel(slot.name)
            .setLongLabel("Doomsday - ${slot.name}")
            .setIcon(IconCompat.createWithBitmap(badgedIcon))
            .setIntent(launchIntent)
            .build()

        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    private fun createBadgedIcon(context: Context, displayNumber: Int): Bitmap {
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Draw the real Doomsday app icon as the base
        val drawable = try {
            context.packageManager.getApplicationIcon(TARGET_PACKAGE)
        } catch (_: Exception) {
            context.packageManager.getApplicationIcon(context.packageName)
        }
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)

        // Draw a high-contrast numbered badge in the bottom-right corner
        val badgeRadius = 42f
        val cx = size - badgeRadius - 8f
        val cy = size - badgeRadius - 8f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E53935")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 52f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }

        canvas.drawCircle(cx, cy, badgeRadius, bgPaint)
        canvas.drawCircle(cx, cy, badgeRadius, borderPaint)
        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(displayNumber.toString(), cx, textY, textPaint)

        return bitmap
    }
}
