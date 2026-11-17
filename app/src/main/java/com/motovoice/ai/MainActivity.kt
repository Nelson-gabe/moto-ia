package com.motovoice.ai

import android.os.Bundle
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

private val Ink = Color(0xFF080B11)
private val Panel = Color(0xFF111722)
private val PanelRaised = Color(0xFF17212E)
private val ElectricBlue = Color(0xFF37D7FF)
private val NeonGreen = Color(0xFF7CF5B2)
private val TextPrimary = Color(0xFFF1F5FA)
private val TextMuted = Color(0xFF93A0B1)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_REQUEST_CONTACTS) ContactPermissionRequest.request(intent.getBooleanExtra(EXTRA_REQUEST_CALL_PERMISSION, false))
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 17)
        window.navigationBarColor = android.graphics.Color.rgb(8, 11, 17)
        window.decorView.systemUiVisibility = 0
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = ElectricBlue,
                secondary = NeonGreen,
                background = Ink,
                surface = Panel,
                onPrimary = Ink,
                onBackground = TextPrimary,
                onSurface = TextPrimary,
            )) {
                MotoVoiceApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_REQUEST_CONTACTS) ContactPermissionRequest.request(intent.getBooleanExtra(EXTRA_REQUEST_CALL_PERMISSION, false))
    }

    companion object {
        const val ACTION_REQUEST_CONTACTS = "com.motovoice.ai.action.REQUEST_CONTACTS"
        const val EXTRA_REQUEST_CALL_PERMISSION = "request_call_permission"
    }
}

@Composable
private fun MotoVoiceApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val settingsRepository = remember(context) { SettingsRepository(context) }
    val settings by settingsRepository.settings.collectAsState(initial = AssistantSettings())
    val session by VoiceSessionStatus.state.collectAsState()
    val audioRoute by BluetoothAudioManager.state.collectAsState()
    val contactPermissionRequest by ContactPermissionRequest.state.collectAsState()
    DisposableEffect(context) {
        BluetoothAudioManager.start(context)
        onDispose { BluetoothAudioManager.stop() }
    }
    val coroutineScope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var assistantStatus by rememberSaveable { mutableStateOf("Listo para iniciar") }
    var hasMicrophonePermission by rememberSaveable {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var showMicrophoneRationale by rememberSaveable { mutableStateOf(false) }
    var showNotificationRationale by rememberSaveable { mutableStateOf(false) }
    var hasNotificationPermission by rememberSaveable {
        mutableStateOf(Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    var pendingVoiceStart by rememberSaveable { mutableStateOf(false) }
    var showContactsRationale by rememberSaveable { mutableStateOf(false) }
    var showCallRationale by rememberSaveable { mutableStateOf(false) }
    var pendingCallPermissionPrompt by rememberSaveable { mutableStateOf(false) }
    var hasContactsPermission by rememberSaveable {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
    }
    var hasCallPermission by rememberSaveable {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
    }
    fun sendContactPermissionResult(contactsGranted: Boolean, callGranted: Boolean) {
        context.startService(
            Intent(context, VoiceCaptureService::class.java)
                .setAction(VoiceCaptureService.ACTION_CONTACT_PERMISSION_RESULT)
                .putExtra(VoiceCaptureService.EXTRA_PERMISSION_GRANTED, contactsGranted)
                .putExtra(VoiceCaptureService.EXTRA_CALL_PERMISSION_GRANTED, callGranted),
        )
    }
    val callPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCallPermission = granted
        sendContactPermissionResult(hasContactsPermission, granted)
    }
    val contactsPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasContactsPermission = granted
        if (!granted) sendContactPermissionResult(false, false)
        else if (pendingCallPermissionPrompt && !hasCallPermission) showCallRationale = true
        else sendContactPermissionResult(true, hasCallPermission)
    }
    LaunchedEffect(contactPermissionRequest) {
        if (!contactPermissionRequest.active) return@LaunchedEffect
        pendingCallPermissionPrompt = contactPermissionRequest.callPermissionNeeded
        ContactPermissionRequest.consume()
        if (!hasContactsPermission) showContactsRationale = true
        else if (pendingCallPermissionPrompt && !hasCallPermission) showCallRationale = true
        else sendContactPermissionResult(true, hasCallPermission)
    }

    fun startVoiceService() {
        assistantStatus = "Iniciando servicio de conducción…"
        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, VoiceCaptureService::class.java).setAction(VoiceCaptureService.ACTION_START),
            )
        } catch (_: IllegalStateException) {
            assistantStatus = "Android no permitió iniciar la sesión desde este estado"
        }
    }

    val microphonePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicrophonePermission = granted
        if (granted) {
            assistantStatus = "Micrófono permitido"
            pendingVoiceStart = true
        } else {
            pendingVoiceStart = false
            assistantStatus = "Permiso denegado · asistente detenido"
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasNotificationPermission = granted
        if (granted) {
            pendingVoiceStart = true
        } else {
            pendingVoiceStart = false
            assistantStatus = "Notificación requerida · asistente detenido"
        }
    }

    LaunchedEffect(pendingVoiceStart, hasMicrophonePermission, hasNotificationPermission) {
        if (!pendingVoiceStart) return@LaunchedEffect
        pendingVoiceStart = false
        if (!hasMicrophonePermission) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
            showNotificationRationale = true
        } else {
            startVoiceService()
        }
    }

    Scaffold(
        containerColor = Ink,
        bottomBar = {
            NavigationBar(containerColor = Panel, contentColor = TextMuted) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = "Inicio") },
                    label = { Text("Inicio") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ElectricBlue,
                        selectedTextColor = ElectricBlue,
                        indicatorColor = ElectricBlue.copy(alpha = 0.13f),
                        unselectedIconColor = TextMuted,
                        unselectedTextColor = TextMuted,
                    ),
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = {
                        if (!session.isActive) selectedTab = 1
                        else assistantStatus = "Detén la sesión para abrir ajustes"
                    },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = "Configuración") },
                    label = { Text("Ajustes") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ElectricBlue,
                        selectedTextColor = ElectricBlue,
                        indicatorColor = ElectricBlue.copy(alpha = 0.13f),
                        unselectedIconColor = TextMuted,
                        unselectedTextColor = TextMuted,
                    ),
                )
            }
        },
    ) { innerPadding ->
        if (selectedTab == 0) {
            DrivingHome(
                status = if (session.isActive || session.phase == VoicePhase.ERROR) session.message else assistantStatus,
                isActive = session.isActive,
                isError = session.phase == VoicePhase.ERROR,
                safeMode = settings.safeMode,
                hasMicrophonePermission = hasMicrophonePermission,
                audioRoute = audioRoute,
                modifier = Modifier.padding(innerPadding),
                onToggle = {
                    if (session.isActive) {
                        context.startService(Intent(context, VoiceCaptureService::class.java).setAction(VoiceCaptureService.ACTION_STOP))
                    } else if (!hasMicrophonePermission) {
                        showMicrophoneRationale = true
                    } else {
                        pendingVoiceStart = true
                    }
                },
            )
        } else {
            SettingsHome(
                safeMode = settings.safeMode,
                pauseForDirections = settings.pauseForDirections,
                aliases = settings.aliases,
                wakePhraseOne = settings.wakePhraseOne,
                wakePhraseTwo = settings.wakePhraseTwo,
                audioRoute = audioRoute,
                modifier = Modifier.padding(innerPadding),
                onSafeModeChange = { enabled -> coroutineScope.launch { settingsRepository.setSafeMode(enabled) } },
                onPauseForDirectionsChange = { enabled -> coroutineScope.launch { settingsRepository.setPauseForDirections(enabled) } },
                onSaveWakePhrases = { first, second -> coroutineScope.launch { settingsRepository.saveWakePhrases(first, second) } },
                onSaveAlias = { nickname, contactName -> coroutineScope.launch { settingsRepository.saveAlias(nickname, contactName) } },
                onRemoveAlias = { nickname -> coroutineScope.launch { settingsRepository.removeAlias(nickname) } },
            )
        }
    }

    if (showMicrophoneRationale) {
        AlertDialog(
            onDismissRequest = { showMicrophoneRationale = false },
            containerColor = PanelRaised,
            title = { Text("Permitir micrófono", color = TextPrimary) },
            text = {
                Text(
                    "MotoVoice necesita el micrófono para reconocer tus comandos durante una sesión que tú inicias. El reconocimiento depende del servicio de voz disponible en el teléfono; el uso sin conexión no está garantizado.",
                    color = TextMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showMicrophoneRationale = false
                    microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Continuar", color = ElectricBlue) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showMicrophoneRationale = false
                    assistantStatus = "Permiso requerido · asistente detenido"
                }) { Text("Ahora no", color = TextMuted) }
            },
        )
    }
    if (showNotificationRationale) {
        AlertDialog(
            onDismissRequest = { showNotificationRationale = false },
            containerColor = PanelRaised,
            title = { Text("Mostrar sesión activa", color = TextPrimary) },
            text = {
                Text(
                    "Android requiere autorización para mostrar la notificación persistente con el control para detener el modo de conducción. Sin ella, MotoVoice no iniciará la sesión.",
                    color = TextMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showNotificationRationale = false
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Continuar", color = ElectricBlue) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showNotificationRationale = false
                    assistantStatus = "Notificación requerida · asistente detenido"
                }) { Text("Ahora no", color = TextMuted) }
            },
        )
    }

    if (showContactsRationale) {
        AlertDialog(
            onDismissRequest = { showContactsRationale = false },
            containerColor = PanelRaised,
            title = { Text("Acceso a contactos", color = TextPrimary) },
            text = { Text("MotoVoice buscará solo el nombre solicitado en tus contactos del teléfono. La agenda no se envía a ningún servicio.", color = TextMuted) },
            confirmButton = {
                TextButton(onClick = {
                    showContactsRationale = false
                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                }) { Text("Continuar", color = ElectricBlue) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showContactsRationale = false
                    sendContactPermissionResult(false, false)
                }) { Text("Ahora no", color = TextMuted) }
            },
        )
    }

    if (showCallRationale) {
        AlertDialog(
            onDismissRequest = {
                showCallRationale = false
                sendContactPermissionResult(hasContactsPermission, false)
            },
            containerColor = PanelRaised,
            title = { Text("Permitir llamadas", color = TextPrimary) },
            text = { Text("Tras tu confirmación verbal, MotoVoice puede solicitar la llamada a Android. Si no concedes este permiso, abrirá el marcador para que completes la llamada.", color = TextMuted) },
            confirmButton = {
                TextButton(onClick = {
                    showCallRationale = false
                    callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
                }) { Text("Continuar", color = ElectricBlue) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCallRationale = false
                    sendContactPermissionResult(hasContactsPermission, false)
                }) { Text("Ahora no", color = TextMuted) }
            },
        )
    }
}

@Composable
private fun DrivingHome(
    status: String,
    isActive: Boolean,
    isError: Boolean,
    safeMode: Boolean,
    hasMicrophonePermission: Boolean,
    audioRoute: AudioRouteState,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0C1420), Ink, Ink)))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Header(safeMode)
        Spacer(Modifier.height(20.dp))
        StatusBadge(status = status, active = isActive)
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (isActive) "Modo conducción activo" else "Tu voz, tu camino.",
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = when {
                isActive -> "La sesión sigue activa con la pantalla bloqueada"
                isError -> "Revisa el servicio de voz y toca para reintentar"
                else -> "Activa el asistente antes de salir"
            },
            color = TextMuted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(22.dp))
        ActivationButton(active = isActive, onClick = onToggle)
        Spacer(Modifier.height(14.dp))
        Text(
            text = when {
                isActive -> "TOCA PARA DETENER"
                isError -> "TOCA PARA REINTENTAR"
                else -> "TOCA PARA ACTIVAR"
            },
            color = if (isActive) NeonGreen else TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.7.sp,
        )
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            ConnectionCard(
                icon = Icons.Rounded.Mic,
                title = "Micrófono",
                value = if (isActive) "Servicio activo" else if (hasMicrophonePermission) "Permiso concedido" else "Permiso requerido",
                active = isActive,
                modifier = Modifier.weight(1f),
            )
            ConnectionCard(
                icon = Icons.Rounded.Bluetooth,
                title = "Audio",
                value = when {
                    audioRoute.bluetoothHasInput -> "Entrada y salida Bluetooth"
                    audioRoute.bluetoothConnected -> "Solo salida Bluetooth"
                    else -> "Sin Bluetooth"
                },
                active = audioRoute.bluetoothConnected,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(14.dp))
        SafetyHint()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Header(safeMode: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF1D7591), Color(0xFF173C59)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text("MOTOVOICE", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
                Text("AI  ·  RIDE ASSISTANT", color = TextMuted, fontSize = 9.sp, letterSpacing = 1.4.sp)
            }
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(Panel)
                .padding(horizontal = 11.dp, vertical = 8.dp),
        ) {
            Text(if (safeMode) "MODO SEGURO" else "MODO NORMAL", color = if (safeMode) NeonGreen else TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        }
    }
}

@Composable
private fun StatusBadge(status: String, active: Boolean) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) Color(0xFF10271F) else Panel)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (active) NeonGreen else TextMuted))
        Spacer(Modifier.width(8.dp))
        Text(status, color = if (active) NeonGreen else TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ActivationButton(active: Boolean, onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "voiceGlow")
    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(
        modifier = Modifier.size(202.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            val diameter = size.minDimension
            drawCircle(
                brush = Brush.radialGradient(listOf((if (active) NeonGreen else ElectricBlue).copy(alpha = 0.16f), Color.Transparent)),
                radius = diameter * 0.5f,
                center = center,
            )
            drawCircle(
                color = (if (active) NeonGreen else ElectricBlue).copy(alpha = 0.20f),
                radius = diameter * 0.39f * pulse,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        Box(
            modifier = Modifier
                .size(150.dp)
                .shadow(24.dp, CircleShape, ambientColor = ElectricBlue.copy(alpha = 0.2f), spotColor = ElectricBlue.copy(alpha = 0.38f))
                .clip(CircleShape)
                .background(Brush.linearGradient(if (active) listOf(Color(0xFF184936), Color(0xFF102820)) else listOf(Color(0xFF164E64), Color(0xFF102C43))))
                .border(1.dp, (if (active) NeonGreen else ElectricBlue).copy(alpha = 0.52f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(
                    if (active) Icons.Rounded.CheckCircle else Icons.Rounded.Mic,
                    contentDescription = if (active) "Detener asistente" else "Activar asistente",
                    tint = if (active) NeonGreen else ElectricBlue,
                    modifier = Modifier.size(42.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(if (active) "DETENER" else "MOTO", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            }
        }
    }
}

@Composable
private fun ConnectionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = if (active) NeonGreen else TextMuted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, color = TextMuted, fontSize = 11.sp)
                Text(value, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SafetyHint() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF111A1B))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Shield, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text("Respuestas breves. Las acciones sensibles requieren confirmación.", color = Color(0xFFB7C5C2), fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun SettingsHome(
    safeMode: Boolean,
    pauseForDirections: Boolean,
    aliases: List<ContactAlias>,
    wakePhraseOne: String,
    wakePhraseTwo: String,
    audioRoute: AudioRouteState,
    modifier: Modifier = Modifier,
    onSafeModeChange: (Boolean) -> Unit,
    onPauseForDirectionsChange: (Boolean) -> Unit,
    onSaveWakePhrases: (String, String) -> Unit,
    onSaveAlias: (String, String) -> Unit,
    onRemoveAlias: (String) -> Unit,
) {
    var nickname by rememberSaveable { mutableStateOf("") }
    var contactName by rememberSaveable { mutableStateOf("") }
    var editableWakePhraseOne by rememberSaveable(wakePhraseOne) { mutableStateOf(wakePhraseOne) }
    var editableWakePhraseTwo by rememberSaveable(wakePhraseTwo) { mutableStateOf(wakePhraseTwo) }
    Column(
        modifier = modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
        Text("Configuración", color = TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Prepara MotoVoice antes del recorrido", color = TextMuted, fontSize = 14.sp, modifier = Modifier.padding(top = 5.dp, bottom = 22.dp))
        SettingSectionTitle("SEGURIDAD", Icons.Rounded.Shield)
        SettingSwitchRow(
            title = "Modo conducción",
            subtitle = "Respuestas cortas y acciones sensibles confirmadas",
            checked = safeMode,
            onCheckedChange = onSafeModeChange,
        )
        Spacer(Modifier.height(10.dp))
        SettingSwitchRow(
            title = "Reducir interrupciones",
            subtitle = "Mantener pausas breves antes de responder",
            checked = pauseForDirections,
            onCheckedChange = onPauseForDirectionsChange,
        )
        Spacer(Modifier.height(24.dp))
        SettingSectionTitle("DISPOSITIVOS", Icons.Rounded.Bluetooth)
        SettingInfoRow("Entrada detectada", audioRoute.input)
        Spacer(Modifier.height(8.dp))
        SettingInfoRow("Salida detectada", audioRoute.output)
        Spacer(Modifier.height(8.dp))
        Text(
            "MotoVoice observa las rutas estándar de Android y no se vincula a una marca. A2DP suele ofrecer salida de música; SCO o BLE Headset puede ofrecer audio bidireccional. El teléfono decide la ruta y algunos cascos solo exponen salida. Q58 Max y otros intercomunicadores requieren prueba física antes de confirmar compatibilidad.",
            color = TextMuted,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(10.dp))
        SettingInfoRow("Contactos", "Se solicitarán al iniciar una llamada o mensaje")
        Spacer(Modifier.height(24.dp))
        SettingSectionTitle("VOZ", Icons.Rounded.Mic)
        SettingInfoRow("Idioma", "Español · motor del dispositivo")
        Spacer(Modifier.height(10.dp))
        Text("Frases para activar el asistente", color = TextMuted, fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = editableWakePhraseOne,
            onValueChange = { editableWakePhraseOne = it.take(40) },
            label = { Text("Frase 1 · por ejemplo, Hola Moto") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = editableWakePhraseTwo,
            onValueChange = { editableWakePhraseTwo = it.take(40) },
            label = { Text("Frase 2 · por ejemplo, Oye Moto") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { onSaveWakePhrases(editableWakePhraseOne, editableWakePhraseTwo) },
            enabled = editableWakePhraseOne.isNotBlank() && editableWakePhraseTwo.isNotBlank() &&
                !editableWakePhraseOne.trim().equals(editableWakePhraseTwo.trim(), ignoreCase = true),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF103C4A)),
        ) {
            Text("Guardar frases", color = ElectricBlue, modifier = Modifier.padding(vertical = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text("La escucha de activación usa un modelo español local. La primera vez necesita Internet para descargarlo (39 MB); después procesa el audio en el teléfono. Di la frase y luego el comando.", color = TextMuted, fontSize = 11.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(24.dp))
        SettingSectionTitle("APODOS DE CONTACTOS", Icons.Rounded.Headphones)
        Text("Relaciona una forma corta de llamar a alguien con el nombre guardado en tus contactos.", color = TextMuted, fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = nickname,
            onValueChange = { nickname = it },
            label = { Text("Apodo · por ejemplo, mamá") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = contactName,
            onValueChange = { contactName = it },
            label = { Text("Nombre como aparece en contactos") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                onSaveAlias(nickname, contactName)
                nickname = ""
                contactName = ""
            },
            enabled = nickname.isNotBlank() && contactName.isNotBlank(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF103C4A)),
        ) {
            Text("Guardar apodo", color = ElectricBlue, modifier = Modifier.padding(vertical = 4.dp))
        }
        if (aliases.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            aliases.forEach { alias ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Panel)
                        .clickable {
                            nickname = alias.nickname
                            contactName = alias.contactName
                        }
                        .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(alias.nickname, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Contacto: ${alias.contactName}", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                        Text("Toca para editar", color = ElectricBlue, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
                    }
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Eliminar apodo ${alias.nickname}",
                        tint = TextMuted,
                        modifier = Modifier.size(42.dp).clip(CircleShape).clickable { onRemoveAlias(alias.nickname) }.padding(11.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Los permisos se pedirán cuando una función los necesite.", color = TextMuted, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun SettingSectionTitle(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
        Icon(icon, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, color = ElectricBlue, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
    }
}

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextMuted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingInfoRow(title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(16.dp)) {
        Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = TextMuted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp))
    }
}
