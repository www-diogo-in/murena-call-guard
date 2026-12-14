package org.murenacallguard.app

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                MurenaCallGuardScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MurenaCallGuardScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { GuardSettingsStore(context) }
    val settings by store.settingsFlow.collectAsState(initial = GuardSettings())
    val logs by store.logsFlow.collectAsState(initial = emptyList())

    var selectedTab by remember { mutableIntStateOf(0) }
    var smsDraft by remember { mutableStateOf("") }

    val roleManager = remember { context.getSystemService(RoleManager::class.java) }
    var isCallScreenerRoleHeld by remember {
        mutableStateOf(roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true)
    }

    var hasContactsPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasSmsPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    LaunchedEffect(settings.autoReplyMessage) {
        if (smsDraft.isBlank()) {
            smsDraft = settings.autoReplyMessage
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isCallScreenerRoleHeld = roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasContactsPerm = grants[Manifest.permission.READ_CONTACTS] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        hasSmsPerm = grants[Manifest.permission.SEND_SMS] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("MurenaCallGuard") },
                actions = {
                    if (selectedTab == 1 && logs.isNotEmpty()) {
                        IconButton(onClick = { scope.launch { store.clearLogs() } }) {
                            Icon(Icons.Default.Delete, contentDescription = "Clear Log")
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Controls") },
                    label = { Text("Controls") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = "Blocked Log") },
                    label = { Text("Blocked (${logs.size})") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (selectedTab == 0) {
                ControlsTab(
                    settings = settings,
                    smsDraft = smsDraft,
                    onSmsDraftChange = { smsDraft = it },
                    onSaveSmsDraft = {
                        scope.launch {
                            store.setAutoReplyMessage(smsDraft)
                            Toast.makeText(context, "Auto-reply message saved", Toast.LENGTH_SHORT).show()
                        }
                    },
                    isRoleHeld = isCallScreenerRoleHeld,
                    onRequestRole = {
                        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                            roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                        } else {
                            Toast.makeText(context, "Call Screening role not available on this device", Toast.LENGTH_SHORT).show()
                        }
                    },
                    hasContactsPerm = hasContactsPerm,
                    hasSmsPerm = hasSmsPerm,
                    onRequestPermissions = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_CONTACTS,
                                Manifest.permission.SEND_SMS,
                                Manifest.permission.READ_PHONE_STATE
                            )
                        )
                    },
                    onToggleGuard = { scope.launch { store.setGuardEnabled(it) } },
                    onToggleNonContacts = { scope.launch { store.setBlockNonContacts(it) } },
                    onTogglePrivate = { scope.launch { store.setBlockPrivateNumbers(it) } },
                    onTogglePtLandlines = { scope.launch { store.setAllowPortugueseLandlines(it) } },
                    onToggleNonPt = { scope.launch { store.setAllowNonPortugueseNumbers(it) } },
                    onToggleAutoSms = { scope.launch { store.setAutoReplySmsEnabled(it) } },
                    onCooldownChange = { scope.launch { store.setSmsCooldownMinutes(it) } },
                    onToggleSilence = { scope.launch { store.setSilenceNotification(it) } },
                    onToggleSkipLog = { scope.launch { store.setSkipCallLog(it) } }
                )
            } else {
                BlockedLogTab(logs = logs)
            }
        }
    }
}

@Composable
private fun ControlsTab(
    settings: GuardSettings,
    smsDraft: String,
    onSmsDraftChange: (String) -> Unit,
    onSaveSmsDraft: () -> Unit,
    isRoleHeld: Boolean,
    onRequestRole: () -> Unit,
    hasContactsPerm: Boolean,
    hasSmsPerm: Boolean,
    onRequestPermissions: () -> Unit,
    onToggleGuard: (Boolean) -> Unit,
    onToggleNonContacts: (Boolean) -> Unit,
    onTogglePrivate: (Boolean) -> Unit,
    onTogglePtLandlines: (Boolean) -> Unit,
    onToggleNonPt: (Boolean) -> Unit,
    onToggleAutoSms: (Boolean) -> Unit,
    onCooldownChange: (Int) -> Unit,
    onToggleSilence: (Boolean) -> Unit,
    onToggleSkipLog: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Setup & Permissions", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Call Screener Role: " + if (isRoleHeld) "Active ✅" else "Not set ⚠️",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!isRoleHeld) {
                    Button(onClick = onRequestRole, modifier = Modifier.fillMaxWidth()) {
                        Text("Set as Default Call Screener")
                    }
                }
                Text(
                    text = "Contacts: ${if (hasContactsPerm) "Granted ✅" else "Missing ⚠️"}  •  SMS: ${if (hasSmsPerm) "Granted ✅" else "Missing ⚠️"}",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!hasContactsPerm || !hasSmsPerm) {
                    val context = LocalContext.current
                    OutlinedButton(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                        Text("Grant Contacts & SMS Permissions")
                    }
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open App Info (Allow Restricted SMS)")
                    }
                }
            }
        }

        SettingSwitchRow(
            title = "Enable Call Blocking",
            subtitle = "Master switch for screening incoming calls",
            checked = settings.guardEnabled,
            onCheckedChange = onToggleGuard
        )

        SettingSwitchRow(
            title = "Block Numbers Not in Contacts",
            subtitle = "Reject calls from anyone not saved in your phonebook",
            checked = settings.blockNonContacts,
            onCheckedChange = onToggleNonContacts
        )

        SettingSwitchRow(
            title = "Block Private / Hidden Numbers",
            subtitle = "Reject restricted, withheld, or unknown caller IDs",
            checked = settings.blockPrivateNumbers,
            onCheckedChange = onTogglePrivate
        )

        SettingSwitchRow(
            title = "Allow Portuguese Landlines",
            subtitle = "Exception for +351 2... or 9-digit numbers starting with 2",
            checked = settings.allowPortugueseLandlines,
            onCheckedChange = onTogglePtLandlines
        )

        SettingSwitchRow(
            title = "Allow Non-Portuguese Numbers",
            subtitle = "Exception for international numbers outside +351",
            checked = settings.allowNonPortugueseNumbers,
            onCheckedChange = onToggleNonPt
        )

        SettingSwitchRow(
            title = "Auto-Send SMS to Blocked Non-Contacts",
            subtitle = "Automatically text rejected callers (private numbers cannot receive SMS)",
            checked = settings.autoReplySmsEnabled,
            onCheckedChange = onToggleAutoSms
        )

        if (settings.autoReplySmsEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = smsDraft,
                    onValueChange = onSmsDraftChange,
                    label = { Text("Automatic SMS Message") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = onSaveSmsDraft, modifier = Modifier.fillMaxWidth()) {
                    Text("Save SMS Message")
                }
                Text(
                    text = "SMS cooldown per number: ${settings.smsCooldownMinutes} min",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = settings.smsCooldownMinutes.toFloat(),
                    onValueChange = { onCooldownChange(it.toInt()) },
                    valueRange = 0f..180f,
                    steps = 5
                )
            }
        }

        SettingSwitchRow(
            title = "Silence Blocked Call Notifications",
            subtitle = "Hide missed-call notifications for blocked numbers",
            checked = settings.silenceNotification,
            onCheckedChange = onToggleSilence
        )

        SettingSwitchRow(
            title = "Hide Blocked Calls from Phone Log",
            subtitle = "Do not record blocked calls in the system dialer history",
            checked = settings.skipCallLog,
            onCheckedChange = onToggleSkipLog
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BlockedLogTab(logs: List<BlockedCallLog>) {
    if (logs.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.Block, contentDescription = null)
            Spacer(Modifier.height(8.dp))
            Text("No blocked calls yet.")
        }
        return
    }

    val fmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(logs) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.callerDisplay, style = MaterialTheme.typography.titleSmall)
                        Text("${item.reason} • ${fmt.format(Date(item.timestampMillis))}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (item.smsSent) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = "SMS Sent",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
