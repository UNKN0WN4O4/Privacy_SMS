package com.example.smsmanager

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.smsmanager.data.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                MainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.getDatabase(context).smsDao() }
    val contactManager = remember { ContactManager(context) }
    val smsRepository = remember { SmsRepository(context) }

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Messages", "Settings")

    val whitelistedNumbers by db.getWhitelistedNumbers().collectAsState(initial = emptyList())
    val hiddenContacts by db.getHiddenContacts().collectAsState(initial = emptyList())

    var newNumber by remember { mutableStateOf("") }
    var newKeyword by remember { mutableStateOf("") }
    var showRestrictedHelp by remember { mutableStateOf(false) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickContact()
    ) { uri ->
        uri?.let {
            val contactId = it.lastPathSegment?.toLongOrNull()
            if (contactId != null) {
                scope.launch {
                    contactManager.hideContact(contactId)
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        // Handle permissions
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.READ_SMS,
                Manifest.permission.SEND_SMS,
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.READ_CONTACTS
            )
        )
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        // Handle result if needed
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(id = R.string.app_name), fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                TabRow(selectedTabIndex = selectedTab) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title) }
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            when (selectedTab) {
                0 -> InboxScreen(smsRepository)
                1 -> SettingsScreen(
                    context = context,
                    whitelistedNumbers = whitelistedNumbers,
                    hiddenContacts = hiddenContacts,
                    newNumber = newNumber,
                    onNumberChange = { newNumber = it },
                    newKeyword = newKeyword,
                    onKeywordChange = { newKeyword = it },
                    showRestrictedHelp = showRestrictedHelp,
                    onShowHelpChange = { showRestrictedHelp = it },
                    onAddWhitelist = {
                        scope.launch {
                            db.addWhitelistedNumber(WhitelistedNumber(newNumber, keyword = newKeyword))
                            newNumber = ""
                            newKeyword = ""
                        }
                    },
                    onRemoveWhitelist = { item ->
                        scope.launch { db.removeWhitelistedNumber(item) }
                    },
                    onHideContact = {
                        val permission = Manifest.permission.READ_CONTACTS
                        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
                            contactPickerLauncher.launch(null)
                        } else {
                            permissionLauncher.launch(arrayOf(permission))
                        }
                    },
                    onRestoreContact = { contact ->
                        scope.launch { contactManager.restoreContact(contact) }
                    },
                    onSetDefault = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val roleManager = context.getSystemService(RoleManager::class.java)
                            if (roleManager?.isRoleAvailable(RoleManager.ROLE_SMS) == true &&
                                !roleManager.isRoleHeld(RoleManager.ROLE_SMS)
                            ) {
                                val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS)
                                roleLauncher.launch(intent)
                            }
                        } else {
                            val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                            intent.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, context.packageName)
                            context.startActivity(intent)
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun InboxScreen(repository: SmsRepository) {
    var messages by remember { mutableStateOf(emptyList<SmsMessage>()) }
    var showCompose by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        messages = repository.getMessages()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { message ->
                MessageItem(
                    message = message,
                    onDelete = {
                        repository.deleteMessage(message.id)
                        messages = repository.getMessages()
                    }
                )
            }
        }

        FloatingActionButton(
            onClick = { showCompose = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Compose")
        }

        if (showCompose) {
            ComposeSmsDialog(
                onDismiss = { showCompose = false },
                onSend = { address, text ->
                    repository.sendMessage(address, text)
                    showCompose = false
                    messages = repository.getMessages()
                }
            )
        }
    }
}

@Composable
fun MessageItem(message: SmsMessage, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = message.address,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                }
            }
            Text(text = message.body, style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = java.text.SimpleDateFormat("MMM dd, HH:mm").format(java.util.Date(message.date)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
fun ComposeSmsDialog(onDismiss: () -> Unit, onSend: (String, String) -> Unit) {
    var address by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("To") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Message") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSend(address, body) },
                enabled = address.isNotBlank() && body.isNotBlank()
            ) {
                Text("Send")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel") }
        }
    )
}

@Composable
fun SettingsScreen(
    context: Context,
    whitelistedNumbers: List<WhitelistedNumber>,
    hiddenContacts: List<HiddenContact>,
    newNumber: String,
    onNumberChange: (String) -> Unit,
    newKeyword: String,
    onKeywordChange: (String) -> Unit,
    showRestrictedHelp: Boolean,
    onShowHelpChange: (Boolean) -> Unit,
    onAddWhitelist: () -> Unit,
    onRemoveWhitelist: (WhitelistedNumber) -> Unit,
    onHideContact: () -> Unit,
    onRestoreContact: (HiddenContact) -> Unit,
    onSetDefault: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "System Status",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onSetDefault,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Set as Default SMS App")
                    }
                    TextButton(
                        onClick = { onShowHelpChange(!showRestrictedHelp) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Facing 'Restricted Settings' error?")
                    }

                    if (showRestrictedHelp) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Fix Restricted Settings:", fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("1. Open System Settings > Apps", style = MaterialTheme.typography.bodySmall)
                                Text("2. Find 'SMSManager' app", style = MaterialTheme.typography.bodySmall)
                                Text("3. Tap ':' (3 dots) in top right corner", style = MaterialTheme.typography.bodySmall)
                                Text("4. Select 'Allow restricted settings'", style = MaterialTheme.typography.bodySmall)
                                Text("5. Return here and try again", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionHeader("Whitelist")
        }

        item {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newNumber,
                            onValueChange = onNumberChange,
                            label = { Text("Phone Number") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = newKeyword,
                            onValueChange = onKeywordChange,
                            label = { Text("Keyword") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        FilledIconButton(
                            onClick = onAddWhitelist,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    whitelistedNumbers.forEach { item ->
                        ListItem(
                            headlineContent = { 
                                Text(item.phoneNumber.ifBlank { "Any Number" }) 
                            },
                            supportingContent = {
                                if (!item.keyword.isNullOrBlank()) {
                                    Text("Keyword: ${item.keyword}", color = MaterialTheme.colorScheme.primary)
                                }
                            },
                            trailingContent = {
                                IconButton(onClick = { onRemoveWhitelist(item) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader("Hidden Contacts")
                Button(onClick = onHideContact) {
                    Icon(Icons.Default.Person, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Hide New")
                }
            }
        }

        if (hiddenContacts.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "No hidden contacts found. Click 'Hide New' to select a contact from your system contacts.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            items(hiddenContacts) { contact ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    ListItem(
                        headlineContent = { Text(contact.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text(contact.phoneNumber) },
                        trailingContent = {
                            Button(
                                onClick = { onRestoreContact(contact) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("Restore")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(vertical = 4.dp)
    )
}
