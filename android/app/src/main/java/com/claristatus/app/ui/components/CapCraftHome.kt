package com.claristatus.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.claristatus.app.ui.theme.*
import com.claristatus.spike.NativeResult
import com.claristatus.spike.WaSpike
import com.claristatus.spike.kv
import com.claristatus.spike.nativeCall
import io.github.artcraftandroid.capcraft.CapCraftEngine
import io.github.artcraftandroid.capcraft.ClariStatusHandoff
import io.github.artcraftandroid.capcraft.ui.CapCraftTheme
import io.github.artcraftandroid.capcraft.ui.common.MediaPickerHost
import io.github.artcraftandroid.capcraft.ui.editor.EditorScreen
import io.github.artcraftandroid.capcraft.ui.home.HomeScreen
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Approved UI spec (Bani, 12 Dec 2026): CapCraft's existing home screen
 * kept as-is underneath (projects, tools, editor unchanged), with our
 * needed buttons added on top — a big prominent Quick Post button
 * and a WhatsApp status chip beside it — plus a Settings entry carrying
 * WhatsApp linking / logout-re-link and licences/about. Visible
 * branding is ClariStatus; the editor's own licence attribution stays
 * in Licences/About as AGPL requires.
 *
 * This is app-side only: the CapCraft library composables are embedded
 * unchanged, no submodule code is modified. Editor export keeps the
 * existing handoff: a finished export is delivered to
 * [onEditorExported] and feeds the existing convert pipeline, exactly
 * as the previous Edit flow did. Encode specs are untouched.
 */
@Composable
fun CapCraftHome(
    isLoadingMetadata: Boolean,
    onQuickConvert: () -> Unit,
    onEditorExported: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf<Result<Unit>?>(null) }
    var editor by remember { mutableStateOf<Triple<String, List<Uri>, String?>?>(null) }

    LaunchedEffect(Unit) {
        ready = CapCraftEngine.init(context).await()
    }
    // Editor export handoff, same contract as the library activity:
    // deliver the exported cache file to the convert pipeline once.
    DisposableEffect(onEditorExported) {
        ClariStatusHandoff.update(
            Intent().putExtra(ClariStatusHandoff.EXTRA_HANDOFF, true)
        )
        ClariStatusHandoff.onExported = { path ->
            editor = null
            onEditorExported(path)
        }
        onDispose {
            ClariStatusHandoff.onExported = null
            ClariStatusHandoff.update(null)
        }
    }

    CapCraftTheme {
        val current = editor
        if (current != null && ready?.isSuccess == true) {
            Box(modifier.fillMaxSize()) {
                EditorScreen(
                    path = current.first,
                    incoming = current.second,
                    then = current.third,
                    close = { editor = null }
                )
                MediaPickerHost()
            }
        } else {
            // Reopen-lag slice: the header (Quick Post + WhatsApp chip +
            // session resume) composes immediately, never gated on
            // CapCraftEngine.init. The top bar is in-flow, not an
            // overlay: its space is reserved above every tab, so it
            // can never cover the Projects filters or the Me tab's
            // first row.
            Column(modifier.fillMaxSize()) {
                HomeTopBar(
                    isLoadingMetadata = isLoadingMetadata,
                    onQuickConvert = onQuickConvert
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (val r = ready) {
                        null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AccentCyan)
                        }
                        else -> r.fold(
                            onSuccess = {
                                Column(Modifier.fillMaxSize()) {
                                    // Recent conversions (#42) mounted
                                    // under the top bar, mount-only:
                                    // repost/delete wired inside the
                                    // card. Height-capped and scrollable
                                    // so a full 20-entry list can never
                                    // squeeze the home below it; renders
                                    // nothing when there are no recents.
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .heightIn(max = 240.dp)
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 16.dp)
                                    ) {
                                        RecentProjectsCard()
                                    }
                                    Box(
                                        Modifier.weight(1f).fillMaxWidth()
                                            .consumeWindowInsets(WindowInsets.statusBars)
                                            .consumeWindowInsets(WindowInsets.navigationBars)
                                    ) {
                                        HomeScreen(
                                            shared = emptyList(),
                                            consumeShared = {},
                                            open = { path, incoming, then ->
                                                editor = Triple(path, incoming, then)
                                            }
                                        )
                                        MediaPickerHost()
                                    }
                                }
                            },
                            onFailure = {
                                // Editor engine failed: Quick Post must
                                // not be blocked by editing, and Settings
                                // stays reachable in the header above.
                                Box(
                                    Modifier.fillMaxSize().padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "The editor could not start. Quick Post still works.",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

private val AccentCyan = Color(0xFF00CAE0)

@Composable
private fun QuickConvertButton(
    isLoadingMetadata: Boolean,
    onQuickConvert: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onQuickConvert,
        enabled = !isLoadingMetadata,
        modifier = modifier.height(56.dp),
        // Slimmer than the default 24dp sides so the label keeps room
        // in a weighted slot on a 360dp screen at font-scale 1.3.
        contentPadding = PaddingValues(horizontal = 10.dp),
        // Variant A: white primary pill in the hero's own style,
        // like the New video / Edit photo cards below it.
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = Color.Black
        ),
        shape = RoundedCornerShape(28.dp)
    ) {
        if (isLoadingMetadata) {
            CircularProgressIndicator(
                color = Color.Black,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "Reading video…",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "Quick Post",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Variant A hero header (Bani/Jarvis, 13 Dec 2026): ClariStatus
 * branding + tagline in the hero gradient, Quick Post primary white
 * pill, WhatsApp chip beside it, Settings gear top-right. The black
 * band is gone: this header carries the hero gradient itself and the
 * single status-bar inset; the home below consumes its insets.
 */
@Composable
private fun HomeTopBar(
    isLoadingMetadata: Boolean,
    onQuickConvert: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSettings by remember { mutableStateOf(false) }
    var showPairing by remember { mutableStateOf(false) }
    val phase = rememberWhatsAppPhase()
    // Checklist item 7: at larger font scales the tagline goes first
    // so Quick Post + Link WhatsApp never crowd each other.
    val showTagline = LocalDensity.current.fontScale <= 1.15f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF27B9D9), Color(0xFF5C9CF0), Color(0xFF8B7CF2))
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "ClariStatus",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showTagline) {
                    Text(
                        "Clear status, full quality",
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                color = Color.White.copy(alpha = 0.25f),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.size(48.dp).clickable { showSettings = true }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
        // Weighted slots + single-line ellipsis: Quick Post and the
        // chip stay fully on screen and tappable at 360dp wide and
        // font-scale 1.3; only label text may ellipsize.
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickConvertButton(
                isLoadingMetadata,
                onQuickConvert,
                modifier = Modifier.weight(1.1f)
            )
            WhatsAppChip(
                phase = phase,
                modifier = Modifier.weight(1f),
                onClick = {
                    // Connected: linking/logout lives in Settings.
                    // Anything else: straight to linking.
                    if (phase == "connected" || phase == "checking") showSettings = true else showPairing = true
                }
            )
        }
    }

    if (showPairing) {
        RustPostDialog(emptyList(), { showPairing = false }, pairingOnly = true)
    }
    if (showSettings) {
        ClariStatusSettingsDialog(
            phase = phase,
            onDismiss = { showSettings = false },
            onLinkWhatsApp = {
                showSettings = false
                showPairing = true
            }
        )
    }
}

@Composable
private fun WhatsAppChip(phase: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // Connected is a quiet glass chip; disconnected escalates to a
    // filled Link WhatsApp pill in the same spot at full tap height.
    val needsLink = phase in listOf(
        "logged-out", "pair-code-error", "pair-code-expired", "pair-error", "error"
    )
    val (label, fullLabel, dot) = when (phase) {
        "connected" -> Triple("WhatsApp · Connected", "WhatsApp connected", EmeraldPrimary)
        // Short visible label so the portrait chip never ellipsises;
        // fullLabel below is the contentDescription screen readers get.
        "checking" -> Triple("Checking…", "Checking connection", WarningYellow)
        "pair-code-pending" -> Triple("Pairing…", "Pairing code waiting", WarningYellow)
        "starting", "disconnected" -> Triple("Resuming…", "WhatsApp resuming", WarningYellow)
        else -> Triple("Link WhatsApp", "Link WhatsApp", ErrorRed)
    }
    Surface(
        color = if (needsLink) AccentCyan else Color.White.copy(alpha = 0.25f),
        shape = RoundedCornerShape(28.dp),
        modifier = modifier.height(56.dp)
            .semantics(mergeDescendants = true) { contentDescription = fullLabel }
            .clickable(onClickLabel = fullLabel, onClick = onClick)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!needsLink) {
                Surface(color = dot, shape = RoundedCornerShape(4.dp), modifier = Modifier.size(8.dp)) {}
            }
            Text(
                label,
                color = if (needsLink) Color.Black else Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Polls the WhatsApp session phase; resumes a saved session once.
 * Seeded from the last known phase and saveable across recreation,
 * with the first poll immediate (before the resume start), so a
 * connected session shows connected instantly on reopen while any
 * reconnect continues in the background.
 */
@Composable
private fun rememberWhatsAppPhase(): String {
    val context = LocalContext.current
    val dbPath = remember { File(context.filesDir, "wa-spike-session.db").absolutePath }
    var phase by rememberSaveable { mutableStateOf(WhatsAppPhaseCache.lastKnown) }
    LaunchedEffect(Unit) {
        suspend fun poll(): String {
            val res = withContext(Dispatchers.IO) { nativeCall { WaSpike.nativeState() } }
            val raw = (res as? NativeResult.Ok)?.value ?: ""
            return phaseAfterPoll(kv(raw, "phase"))
        }
        // Immediate first poll: if the bot is already running (the
        // common reopen case) this returns the true phase at once.
        // "not-started" before the resume below must not overwrite a
        // seeded connected state.
        val first = poll()
        if (first != "not-started") {
            phase = first
            WhatsAppPhaseCache.lastKnown = first
        }
        withContext(Dispatchers.IO) {
            SessionStartGuard.run { nativeCall { WaSpike.nativeStart(dbPath, "") } }
        }
        while (true) {
            phase = poll()
            WhatsAppPhaseCache.lastKnown = phase
            if (phase in listOf("starting", "disconnected")) {
                // Bounded trigger: native decides stuck by phase-age,
                // attempt cap and backoff; reuse is a no-op before that.
                withContext(Dispatchers.IO) {
                    SessionStartGuard.run { nativeCall { WaSpike.nativeStart(dbPath, "") } }
                }
            }
            delay(2_000)
        }
    }
    return phase
}

/**
 * Settings: WhatsApp linking, logout/re-link, licences, about.
 * Share and PC Companion routes are demoted, not removed: they stay
 * reachable from the success dialogs as secondary actions.
 */
@Composable
private fun ClariStatusSettingsDialog(
    phase: String,
    onDismiss: () -> Unit,
    onLinkWhatsApp: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val dbPath = remember { File(context.filesDir, "wa-spike-session.db").absolutePath }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Settings", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, color = TextPrimary)
                when (page) {
                    "licences" -> LicencesPage { page = null }
                    "about" -> AboutPage(context) { page = null }
                    else -> {
                        SettingsRow(
                            when (phase) { "connected" -> "WhatsApp connected"; "checking" -> "Checking connection"; else -> "Link WhatsApp" },
                            "Pair this phone for direct Status posting"
                        ) { onLinkWhatsApp() }
                        SettingsRow("Logout / re-link WhatsApp", "Clear the saved session and pair again") {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    val r = nativeCall { WaSpike.nativeLogout() }
                                    val deleted = listOf("", "-wal", "-shm", "-journal").all {
                                        val f = File(dbPath + it); !f.exists() || f.delete()
                                    }
                                    r is NativeResult.Ok && deleted
                                }
                                if (ok) onLinkWhatsApp() else message = "Logout failed"
                            }
                        }
                        SettingsRow("Licences", "Open-source licences and notices") { page = "licences" }
                        UpdateCard()
                        SettingsRow("About ClariStatus", "Version and credits") { page = "about" }
                        message?.let { Text(it, color = ErrorRed) }
                    }
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text("Close", color = TextSecondary)
            }
            }
        }
    }
}

@Composable
private fun SettingsRow(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(title, color = TextPrimary, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextSecondary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun LicencesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val files = remember {
        runCatching { context.assets.list("licences")?.sorted().orEmpty() }
            .getOrDefault(emptyList())
    }
    var selected by remember { mutableStateOf<String?>(null) }
    val text = remember(selected) {
        selected?.let { name ->
            runCatching {
                context.assets.open("licences/$name").bufferedReader().use { it.readText() }
            }.getOrDefault("Could not read $name")
        }
    }
    Text("Licences", fontWeight = FontWeight.Bold, color = TextPrimary)
    if (selected == null) {
        if (files.isEmpty()) Text("No licence files found.", color = TextSecondary)
        files.forEach { name ->
            Text(
                name,
                color = AccentCyan,
                modifier = Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { selected = name }
                    .padding(vertical = 12.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
            )
        }
    } else {
        Text(selected!!, fontWeight = FontWeight.Bold, color = TextPrimary)
        Text(text.orEmpty(), color = TextSecondary, fontSize = 12.sp)
    }
    TextButton(onClick = { if (selected != null) selected = null else onBack() }) {
        Text("Back", color = TextSecondary)
    }
}

@Composable
private fun AboutPage(context: Context, onBack: () -> Unit) {
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
    }
    Text("About ClariStatus", fontWeight = FontWeight.Bold, color = TextPrimary)
    Text(
        "ClariStatus $version\n\n" +
            "Convert videos for WhatsApp Status at full quality and post " +
            "them directly from your phone.\n\n" +
            "The video editor is CapCraft (AGPL-3.0); its licence and " +
            "notices are in Settings → Licences.",
        color = TextSecondary
    )
    TextButton(onClick = onBack) { Text("Back", color = TextSecondary) }
}
