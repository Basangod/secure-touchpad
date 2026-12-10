package com.example.securetouchpad

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                TouchpadScreen()
            }
        }
    }
}

// Standard USB/Bluetooth HID Descriptor for a 3-button Mouse with Vertical Scroll Wheel
private val HID_MOUSE_DESCRIPTOR = byteArrayOf(
    0x05, 0x01,       // Usage Page (Generic Desktop)
    0x09, 0x02,       // Usage (Mouse)
    0xA1.toByte(), 0x01, // Collection (Application)
    0x09, 0x01,       //   Usage (Pointer)
    0xA1.toByte(), 0x00, //   Collection (Physical)
    0x05, 0x09,       //     Usage Page (Buttons)
    0x19, 0x01,       //     Usage Minimum (1)
    0x29, 0x03,       //     Usage Maximum (3)
    0x15, 0x00,       //     Logical Minimum (0)
    0x25, 0x01,       //     Logical Maximum (1)
    0x95.toByte(), 0x03, //     Report Count (3 buttons)
    0x75, 0x01,       //     Report Size (1 bit each)
    0x81.toByte(), 0x02, //     Input (Data, Variable, Absolute)
    0x95.toByte(), 0x01, //     Report Count (1)
    0x75, 0x05,       //     Report Size (5 bits padding)
    0x81.toByte(), 0x03, //     Input (Constant)
    0x05, 0x01,       //     Usage Page (Generic Desktop)
    0x09, 0x30,       //     Usage (X)
    0x09, 0x31,       //     Usage (Y)
    0x09, 0x38,       //     Usage (Wheel)
    0x15, 0x81.toByte(), //     Logical Minimum (-127)
    0x25, 0x7F,       //     Logical Maximum (127)
    0x75, 0x08,       //     Report Size (8 bits each)
    0x95.toByte(), 0x03, //     Report Count (3: X, Y, Wheel)
    0x81.toByte(), 0x06, //     Input (Data, Variable, Relative)
    0xC0.toByte(),    //   End Collection
    0xC0.toByte()     // End Collection
)

@OptIn(ExperimentalComposeUiApi::class)
@SuppressLint("MissingPermission")
@Composable
fun TouchpadScreen() {
    val context = LocalContext.current
    val bluetoothManager = remember {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    }
    val bluetoothAdapter = bluetoothManager?.adapter

    var hasPermissions by remember { mutableStateOf(checkBtPermissions(context)) }
    var isTouchpadEnabled by remember { mutableStateOf(false) }
    var connectionStatus by remember { mutableStateOf("Off (Normal Bluetooth Mode)") }
    var hidDeviceProxy by remember { mutableStateOf<BluetoothHidDevice?>(null) }
    var connectedHost by remember { mutableStateOf<BluetoothDevice?>(null) }
    var pairedDevices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var selectedLaptop by remember { mutableStateOf<BluetoothDevice?>(null) }

    // Connect TouchpadEngine to the active Bluetooth HID connection
    val touchpadEngine = remember {
        TouchpadEngine(sensitivity = 1.4f) { report ->
            val hid = hidDeviceProxy
            val host = connectedHost
            if (hid != null && host != null) {
                hid.sendReport(host, 0, report)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasPermissions = results.values.all { it }
        if (hasPermissions) {
            pairedDevices = bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
            selectedLaptop = pairedDevices.firstOrNull()
        }
    }

    LaunchedEffect(hasPermissions) {
        if (!hasPermissions && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
            )
        } else if (hasPermissions) {
            pairedDevices = bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
            selectedLaptop = pairedDevices.firstOrNull()
        }
    }

    // Toggle Touchpad HID Profile ON / OFF
    fun toggleTouchpad(enable: Boolean) {
        isTouchpadEnabled = enable
        if (!enable) {
            connectedHost?.let { hidDeviceProxy?.disconnect(it) }
            hidDeviceProxy?.unregisterApp()
            hidDeviceProxy?.let { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
            hidDeviceProxy = null
            connectedHost = null
            connectionStatus = "Off (Normal Bluetooth Mode)"
            return
        }

        val target = selectedLaptop
        if (target == null) {
            connectionStatus = "Select your paired laptop first"
            isTouchpadEnabled = false
            return
        }

        connectionStatus = "Registering HID profile..."
        bluetoothAdapter?.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                val hid = proxy as BluetoothHidDevice
                hidDeviceProxy = hid

                val sdp = BluetoothHidDeviceAppSdpSettings(
                    "Phone Touchpad",
                    "Secure Bluetooth Trackpad",
                    "Custom",
                    BluetoothHidDevice.SUBCLASS1_MOUSE,
                    HID_MOUSE_DESCRIPTOR
                )

                hid.registerApp(sdp, null, null, Executors.newSingleThreadExecutor(), object : BluetoothHidDevice.Callback() {
                    override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                        if (registered) {
                            connectionStatus = "Connecting to ${target.name}..."
                            hid.connect(target)
                        } else {
                            connectionStatus = "HID Unregistered"
                        }
                    }

                    override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
                        when (state) {
                            BluetoothProfile.STATE_CONNECTED -> {
                                connectedHost = device
                                connectionStatus = "Connected to ${device?.name}"
                            }
                            BluetoothProfile.STATE_DISCONNECTED -> {
                                connectedHost = null
                                connectionStatus = "Disconnected"
                            }
                        }
                    }
                })
            }

            override fun onServiceDisconnected(profile: Int) {
                hidDeviceProxy = null
                connectedHost = null
            }
        }, BluetoothProfile.HID_DEVICE)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .padding(16.dp)
    ) {
        // Top Control Card
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Laptop Touchpad Mode", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(connectionStatus, fontSize = 13.sp, color = if (connectedHost != null) Color(0xFF4CAF50) else Color.Gray)
                    }
                    Switch(
                        checked = isTouchpadEnabled,
                        onCheckedChange = { toggleTouchpad(it) },
                        modifier = Modifier.testTag("power_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Cycle through paired Bluetooth devices to pick your laptop
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Target: ${selectedLaptop?.name ?: "None paired"}",
                        color = Color.LightGray,
                        fontSize = 14.sp
                    )
                    Row {
                        TextButton(onClick = {
                            if (pairedDevices.isNotEmpty()) {
                                val nextIdx = (pairedDevices.indexOf(selectedLaptop) + 1) % pairedDevices.size
                                selectedLaptop = pairedDevices[nextIdx]
                            }
                        }) {
                            Text("Switch Device")
                        }
                        TextButton(onClick = {
                            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 60)
                            }
                            context.startActivity(intent)
                        }) {
                            Text("Pair New")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Full-Screen Gesture Touchpad Area (No Buttons)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .testTag("touchpad_surface")
                .background(Color(0xFF1A1A1A), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFF333333), RoundedCornerShape(16.dp))
                .pointerInteropFilter { event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            touchpadEngine.onDown(event.x, event.y, System.currentTimeMillis())
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            touchpadEngine.onPointerDown(event.pointerCount)
                        }
                        MotionEvent.ACTION_MOVE -> {
                            touchpadEngine.onMove(event.x, event.y, event.pointerCount)
                        }
                        MotionEvent.ACTION_UP -> {
                            touchpadEngine.onUp(System.currentTimeMillis())
                        }
                    }
                    true
                }
        ) {
            Text(
                text = "1-Finger: Move / Tap Left-Click\n2-Finger: Scroll / Tap Right-Click",
                color = Color.DarkGray,
                fontSize = 14.sp
            )
        }
    }
}

private fun checkBtPermissions(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}