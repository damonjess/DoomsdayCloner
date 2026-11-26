package com.custom.doomsdaycloner

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Palette taken from the game's survival key art: scorched charcoal, ember rust, bone. */
private object Apoc {
    val Bg = Color(0xFF0C0A09)
    val BgTop = Color(0xFF17110C)
    val Panel = Color(0xFF171310)
    val PanelRaised = Color(0xFF201914)
    val Edge = Color(0xFF2C241C)
    val Ember = Color(0xFFE2571F)
    val Rust = Color(0xFFB8401A)
    val Amber = Color(0xFFE9A03C)
    val Bone = Color(0xFFEDE2CF)
    val Muted = Color(0xFF9C8F7C)
    val Lime = Color(0xFFB7D35A)
    val Danger = Color(0xFFE05B4A)
    val OnEmber = Color(0xFF1B0C05)
}

private val ApocColors = darkColorScheme(
    primary = Apoc.Ember,
    onPrimary = Apoc.OnEmber,
    secondary = Apoc.Amber,
    onSecondary = Apoc.OnEmber,
    tertiary = Apoc.Lime,
    background = Apoc.Bg,
    onBackground = Apoc.Bone,
    surface = Apoc.Panel,
    onSurface = Apoc.Bone,
    surfaceVariant = Apoc.PanelRaised,
    onSurfaceVariant = Apoc.Muted,
    outline = Apoc.Edge,
    error = Apoc.Danger
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = 0xFF0C0A09.toInt()
        @Suppress("DEPRECATION")
        window.navigationBarColor = 0xFF0C0A09.toInt()
        setContent {
            MaterialTheme(colorScheme = ApocColors) {
                val failure = DoomsdayClonerApp.initFailure
                if (failure != null) {
                    EngineErrorScreen(failure)
                } else {
                    DoomsdayDashboard()
                }
            }
        }
    }
}

@Composable
private fun EngineErrorScreen(message: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Apoc.BgTop, Apoc.Bg)))
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "LAUNCHER ENGINE OFFLINE",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.sp,
            color = Apoc.Danger
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "The sandbox failed to start",
            fontSize = 22.sp,
            fontWeight = FontWeight.Black,
            color = Apoc.Bone
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = message, fontSize = 13.sp, color = Apoc.Bone)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Slots cannot start until this is fixed. Full stack trace is logged under the DoomsdayCloner tag.",
            fontSize = 12.sp,
            color = Apoc.Muted
        )
    }
}

@Composable
private fun ApocHeader(baseInstalled: Boolean) {
    Box(modifier = Modifier.fillMaxWidth().height(206.dp)) {
        Image(
            painter = painterResource(R.drawable.banner_doomsday),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )
        // Scrim so the title stays legible over the burning skyline.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xCC0C0A09),
                        0.45f to Color(0x880C0A09),
                        1f to Apoc.Bg
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 18.dp, end = 18.dp, bottom = 14.dp)
        ) {
            Text(
                text = "DOOMSDAY",
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 4.sp,
                color = Apoc.Bone
            )
            Text(
                text = "MULTI-LAUNCHER",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 6.sp,
                color = Apoc.Amber
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HeaderTag("5 SLOTS")
                HeaderTag("ISOLATED")
                HeaderTag(if (baseInstalled) "GAME READY" else "NO GAME")
            }
        }
        // Ember hairline closing the banner.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Apoc.Ember, Apoc.Rust, Color.Transparent)
                    )
                )
        )
    }
}

@Composable
private fun HeaderTag(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0x66000000))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            color = Apoc.Muted
        )
    }
}

@Composable
private fun WarningCard(
    title: String,
    body: String,
    accent: Color,
    action: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Apoc.PanelRaised,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title.uppercase(Locale.US),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = accent
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(text = body, fontSize = 13.sp, color = Apoc.Bone)
            if (action != null) {
                Spacer(modifier = Modifier.height(10.dp))
                action()
            }
        }
    }
}

@Composable
fun DoomsdayDashboard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var baseInstalled by remember { mutableStateOf(AccountManager.isBaseGameInstalled(context)) }
    var allFilesAccess by remember { mutableStateOf(AccountManager.hasAllFilesAccess()) }
    var slots by remember { mutableStateOf<List<AccountSlot>>(emptyList()) }
    var busySlotId by remember { mutableStateOf<Int?>(null) }
    var editingSlot by remember { mutableStateOf<AccountSlot?>(null) }
    var sourceWarning by remember { mutableStateOf(AccountManager.sourceWarning(context)) }

    // The cloned game runs under this app's identity, so the game's permission checks
    // (notifications, media) are answered by what THIS app has been granted.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }
    LaunchedEffect(Unit) {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) {
                add(Manifest.permission.POST_NOTIFICATIONS)
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
                add(Manifest.permission.READ_MEDIA_AUDIO)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }

    fun refreshSlots() {
        scope.launch {
            baseInstalled = AccountManager.isBaseGameInstalled(context)
            sourceWarning = AccountManager.sourceWarning(context)
            slots = withContext(Dispatchers.IO) { AccountManager.loadAllSlots(context) }
        }
    }

    LaunchedEffect(Unit) { refreshSlots() }

    // Re-check once the user comes back from the "All files access" settings screen
    val activity = context as? ComponentActivity
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                allFilesAccess = AccountManager.hasAllFilesAccess()
                refreshSlots()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Apoc.BgTop, Apoc.Bg), startY = 0f))
            .statusBarsPadding()
    ) {
        ApocHeader(baseInstalled)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 22.dp)
        ) {
            if (!baseInstalled) {
                item {
                    WarningCard(
                        title = "Game not installed",
                        body = "Install Doomsday: Last Survivors from the Play Store first. This launcher clones your installed copy into 5 separate sandboxes.",
                        accent = Apoc.Danger
                    )
                }
            }

            if (baseInstalled && !allFilesAccess) {
                item {
                    WarningCard(
                        title = "All-files access required",
                        body = "The sandbox needs read access to shared storage for Doomsday's assets. Without it the cloned game stalls at \"loading shared assets\".",
                        accent = Apoc.Amber
                    ) {
                        Button(
                            onClick = { AccountManager.requestAllFilesAccess(context) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Apoc.Ember,
                                contentColor = Apoc.OnEmber
                            ),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Allow all files access", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (baseInstalled && sourceWarning != null) {
                item {
                    WarningCard(
                        title = "Clone source may be incomplete",
                        body = sourceWarning!!,
                        accent = Apoc.Rust
                    )
                }
            }

            items(slots, key = { it.userId }) { slot ->
                val isBusy = busySlotId == slot.userId
                SlotCard(
                    slot = slot,
                    isBusy = isBusy,
                    enabled = baseInstalled && busySlotId == null,
                    onLaunch = {
                        busySlotId = slot.userId
                        scope.launch {
                            val res = AccountManager.setupAndLaunch(slot.userId)
                            res.onFailure {
                                Toast.makeText(context, it.message ?: "Error", Toast.LENGTH_LONG).show()
                            }
                            busySlotId = null
                            refreshSlots()
                        }
                    },
                    onRename = { editingSlot = slot },
                    onPin = { AccountManager.pinSlotToHomeScreen(context, slot) },
                    onSyncUpdate = {
                        busySlotId = slot.userId
                        scope.launch {
                            val res = AccountManager.updateClone(slot.userId)
                            Toast.makeText(
                                context,
                                if (res.isSuccess) "${slot.name} synced to latest game version"
                                else res.exceptionOrNull()?.message ?: "Sync failed",
                                Toast.LENGTH_SHORT
                            ).show()
                            busySlotId = null
                            refreshSlots()
                        }
                    }
                )
            }

            item {
                Text(
                    text = "DOOMSDAY: LAST SURVIVORS  •  5 ISOLATED SLOTS",
                    fontSize = 9.sp,
                    letterSpacing = 2.sp,
                    color = Apoc.Edge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    editingSlot?.let { slot ->
        var draftName by remember(slot) { mutableStateOf(slot.name) }
        AlertDialog(
            onDismissRequest = { editingSlot = null },
            containerColor = Apoc.PanelRaised,
            titleContentColor = Apoc.Bone,
            textContentColor = Apoc.Muted,
            title = {
                Text(
                    text = "RENAME SURVIVOR",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.5.sp,
                    color = Apoc.Amber
                )
            },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text("Slot ${slot.userId + 1} name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Apoc.Ember,
                        unfocusedBorderColor = Apoc.Edge,
                        focusedLabelColor = Apoc.Amber,
                        cursorColor = Apoc.Ember
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    AccountManager.saveSlotName(context, slot.userId, draftName)
                    editingSlot = null
                    refreshSlots()
                }) { Text("Save", color = Apoc.Amber, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { editingSlot = null }) { Text("Cancel", color = Apoc.Muted) }
            }
        )
    }
}

@Composable
private fun SlotCard(
    slot: AccountSlot,
    isBusy: Boolean,
    enabled: Boolean,
    onLaunch: () -> Unit,
    onRename: () -> Unit,
    onPin: () -> Unit,
    onSyncUpdate: () -> Unit
) {
    val ready = slot.isCloned
    val number = String.format(Locale.US, "%02d", slot.userId + 1)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Apoc.Panel,
        border = BorderStroke(1.dp, if (ready) Apoc.Ember.copy(alpha = 0.5f) else Apoc.Edge),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onLaunch)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (ready) Brush.linearGradient(listOf(Apoc.Ember, Apoc.Rust))
                        else Brush.linearGradient(listOf(Color(0xFF2B2420), Color(0xFF181411)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = Apoc.Bone
                    )
                } else {
                    Text(
                        text = number,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp,
                        color = if (ready) Apoc.OnEmber else Apoc.Muted
                    )
                }
            }

            Spacer(modifier = Modifier.width(11.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (ready) "SLOT $number • DEPLOYED" else "SLOT $number • EMPTY",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.8.sp,
                    color = if (ready) Apoc.Amber else Apoc.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = slot.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Apoc.Bone,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        isBusy -> "Initializing..."
                        ready -> "Ready • Launch"
                        else -> "Not set up • Tap to clone"
                    },
                    fontSize = 11.sp,
                    color = if (ready) Apoc.Lime else Apoc.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Four 48dp icon buttons squeeze the name to a few characters; the actions
            // use a compact 32dp target instead (the whole card is tappable to launch).
            IconButton(
                onClick = onRename,
                enabled = enabled,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = "Rename",
                    tint = Apoc.Muted,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (ready) {
                IconButton(
                    onClick = onSyncUpdate,
                    enabled = enabled,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.Sync,
                        contentDescription = "Sync Game Update",
                        tint = Apoc.Amber,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(
                onClick = onPin,
                enabled = enabled,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.PushPin,
                    contentDescription = "Pin to Home Screen",
                    tint = Apoc.Rust,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onLaunch,
                enabled = enabled,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Launch",
                    tint = if (ready) Apoc.Lime else Apoc.Muted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
