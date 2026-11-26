package com.custom.doomsdaycloner

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore
import java.io.File

data class AccountSlot(
    val userId: Int,
    val name: String,
    val isCloned: Boolean
)

object AccountManager {
    const val TARGET_PACKAGE = "com.igg.android.doomsdaylastsurvivors"
    private const val PREFS_NAME = "doomsday_slots_prefs"
    private const val MERGED_APK_NAME = "doomsday_merged.apk"
    const val SLOT_COUNT = 5
    private const val TAG = "DoomsdayCloner"

    /**
     * Checks app-private external storage first (zero permissions needed),
     * then /sdcard/Download/doomsday_merged.apk.
     */
    fun findMergedApk(): File? {
        val extRoot = Environment.getExternalStorageDirectory()
        val candidates = listOf(
            File(extRoot, "Android/data/com.custom.doomsdaycloner/files/$MERGED_APK_NAME"),
            File(extRoot, "Download/$MERGED_APK_NAME")
        )
        return candidates.firstOrNull { it.exists() && it.isFile && it.length() > 0L }
    }

    /**
     * Returns a human-readable warning if the clone would be built from an incomplete source
     * (e.g. the Play Store copy is split into several APKs but only base.apk gets cloned,
     * or the merged APK exists but can't be read yet). Null means the source looks fine.
     */
    fun sourceWarning(context: Context): String? {
        if (findMergedApk() != null) return null
        if (!hasAllFilesAccess()) {
            return "Can't look for doomsday_merged.apk in Download until all-files access is granted. " +
                "Until then the clone is built from the installed game only."
        }
        return try {
            val info = context.packageManager.getApplicationInfo(TARGET_PACKAGE, 0)
            val splits = info.splitSourceDirs
            if (splits != null && splits.isNotEmpty()) {
                "The installed game is split into ${splits.size + 1} APKs. Cloning it directly only copies " +
                    "the base APK, so assets/libs can be missing and loading can hang. " +
                    "Put doomsday_merged.apk in Download, then tap Sync on each slot."
            } else null
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun isBaseGameInstalled(context: Context): Boolean {
        if (findMergedApk() != null) return true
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

    fun hasAllFilesAccess(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
    }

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
        } catch (t: Throwable) {
            // Swallowing this used to make an engine failure look like "slot not cloned",
            // which silently triggered a reinstall. Keep the slot state but log loudly.
            Log.e(TAG, "Could not query installed apps for slot $userId", t)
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

    private fun installIntoSlot(userId: Int): Result<Unit> {
        val mergedApk = findMergedApk()
        Log.i(TAG, "Installing into slot $userId from " +
            (mergedApk?.let { "${it.absolutePath} (${it.length() / (1024 * 1024)} MB)" } ?: "installed package $TARGET_PACKAGE (base APK only)"))
        val installResult = if (mergedApk != null) {
            BlackBoxCore.get().installPackageAsUser(mergedApk, userId)
        } else {
            BlackBoxCore.get().installPackageAsUser(TARGET_PACKAGE, userId)
        }
        return if (installResult.success) {
            Result.success(Unit)
        } else {
            val sourceLabel = mergedApk?.name ?: TARGET_PACKAGE
            Result.failure(
                IllegalStateException(
                    installResult.msg ?: "Failed to install $sourceLabel into slot ${userId + 1}"
                )
            )
        }
    }

    /**
     * Installs from doomsday_merged.apk (if present) or the installed package, then launches.
     * Note: Installing a ~1.3 GB merged APK takes 15-30 seconds the first time.
     */
    suspend fun setupAndLaunch(userId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (!isSlotCloned(userId)) {
                val installRes = installIntoSlot(userId)
                if (installRes.isFailure) return@withContext installRes
            }
            Log.i(TAG, "Launching $TARGET_PACKAGE in slot $userId")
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
     * Re-installs from doomsday_merged.apk (or Play Store package) without wiping saved logins.
     */
    suspend fun updateClone(userId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            installIntoSlot(userId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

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

        val drawable = try {
            context.packageManager.getApplicationIcon(TARGET_PACKAGE)
        } catch (_: Exception) {
            context.packageManager.getApplicationIcon(context.packageName)
        }
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)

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