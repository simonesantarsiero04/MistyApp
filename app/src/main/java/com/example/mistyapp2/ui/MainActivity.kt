package com.example.mistyapp2.ui

import com.example.mistyapp2.R

import com.example.mistyapp2.ui.adapter.MistyAdapter
import com.example.mistyapp2.ui.adapter.WifiAdapter
import com.example.mistyapp2.ui.state.MistyConnectionState
import com.example.mistyapp2.ui.viewmodel.MistyViewModel

import android.Manifest
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.delay
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    companion object {
        // L'utente torna da ControlActivity dopo aver disconnesso Misty dalla WiFi
        const val EXTRA_SHOW_WIFI = "extra_show_wifi"
        // L'utente torna da ControlActivity per scansionare una nuova Misty via BT
        const val EXTRA_RESET     = "extra_reset"
    }

    private val viewModel: MistyViewModel by lazy {
        ViewModelProvider(this)[MistyViewModel::class.java]
    }

    private lateinit var statusTextView: TextView
    private lateinit var btnConnect: Button
    private lateinit var recyclerView: RecyclerView
    private lateinit var mistyAdapter: MistyAdapter
    private lateinit var scanContainer: View
    private lateinit var scanProgressBar: ProgressBar
    private lateinit var tvScanHint: TextView
    private lateinit var connectionProgressContainer: View
    private lateinit var btnTryAgain: Button

    private var currentIp: String = ""
    private var currentRete: String = ""
    private var hasNavigatedToControl = false

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            // Mostra subito il hint e avvia la scansione BLE.
            // Il RecyclerView apparirà solo quando almeno una Misty viene trovata.
            statusTextView.text = "Searching for Misty"
            tvScanHint.visibility = View.VISIBLE
            viewModel.startScanning()
        } else {
            scanProgressBar.visibility = View.INVISIBLE
            btnConnect.visibility = View.VISIBLE
            statusTextView.text = "Permissions not granted.\nOpen Bluetooth and geolocation."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        setupAdapters()
        setupButtonListeners()
        observeViewModel()

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent) {
        when {
            i.getBooleanExtra(EXTRA_SHOW_WIFI, false) -> handleShowWifiExtra()
            i.getBooleanExtra(EXTRA_RESET, false)     -> handleReset()
        }
    }

    // L'utente ha disconnesso Misty dal WiFi in ControlActivity.
    // Usa il ViewModel DI QUESTA Activity (che ha ancora la connessione BLE) per avviare la
    // selezione della rete, esattamente come se Misty fosse stata trovata senza WiFi.
    private fun handleShowWifiExtra() {
        hasNavigatedToControl = false
        scanContainer.visibility = View.GONE
        recyclerView.visibility = View.GONE
        tvScanHint.visibility = View.GONE
        btnTryAgain.visibility = View.GONE
        // Questo cambia connectionState â†’ WifiSetupRequired sul ViewModel di questa Activity,
        // attivando l'observer che chiama requestWifiNetworks() via BLE.
        viewModel.showWifiSetup()
    }

    // L'utente vuole connettersi a una nuova Misty: torna allo stato iniziale.
    private fun handleReset() {
        hasNavigatedToControl = false
        // Resetta lo stato del ViewModel (connectionState â†’ Idle, wifiNetworks â†’ vuota).
        // Senza questo, la re-emissione di IpFound o wifiNetworks farebbe ripartire la
        // navigazione verso ControlActivity o mostrerebbe la lista reti precedente.
        viewModel.disconnect()
        recyclerView.visibility = View.GONE
        connectionProgressContainer.visibility = View.GONE
        btnTryAgain.visibility = View.GONE
        tvScanHint.visibility = View.GONE
        statusTextView.text = "Connect to your Misty"
        statusTextView.textSize = 22f
        scanContainer.visibility = View.VISIBLE
        btnConnect.visibility = View.VISIBLE
        scanProgressBar.visibility = View.INVISIBLE
        mistyAdapter.submitList(emptyList())
    }

    // -------------------------------------------------------------------------
    // Setup
    // -------------------------------------------------------------------------

    private fun bindViews() {
        statusTextView              = findViewById(R.id.statusTextView)
        btnConnect                  = findViewById(R.id.btnConnect)
        recyclerView                = findViewById(R.id.recyclerView)
        scanContainer               = findViewById(R.id.scanContainer)
        scanProgressBar             = findViewById(R.id.scanProgressBar)
        tvScanHint                  = findViewById(R.id.tvScanHint)
        connectionProgressContainer = findViewById(R.id.connectionProgressContainer)
        btnTryAgain                 = findViewById(R.id.btnTryAgain)

        recyclerView.layoutManager = LinearLayoutManager(this)
    }

    private fun setupAdapters() {
        mistyAdapter = MistyAdapter { robotCliccato ->
            tvScanHint.visibility = View.GONE
            viewModel.stopScanning()
            statusTextView.text = "Connecting to MISTY_${robotCliccato.name}"
            recyclerView.visibility = View.GONE
            showConnectionProgress()
            viewModel.connectToRobot(robotCliccato.address)
        }
        recyclerView.adapter = mistyAdapter
    }

    private fun setupButtonListeners() {
        btnConnect.setOnClickListener {
            btnConnect.visibility = View.INVISIBLE
            scanProgressBar.visibility = View.VISIBLE
            tvScanHint.visibility = View.GONE
            mistyAdapter.submitList(emptyList())
            controllaERichiediPermessi()
        }

        btnTryAgain.setOnClickListener {
            btnTryAgain.visibility = View.GONE
            tvScanHint.visibility = View.VISIBLE
            statusTextView.text = "Select your Misty:"
            recyclerView.adapter = mistyAdapter
            recyclerView.visibility = View.VISIBLE
            viewModel.startScanning()
        }
    }

    // -------------------------------------------------------------------------
    // ViewModel observers
    // -------------------------------------------------------------------------

    private fun observeViewModel() {
        val wifiAdapter = WifiAdapter { reteCliccata -> mostraPopupPassword(reteCliccata) }

        // Dispositivi BLE trovati: mostra la lista solo quando arriva il primo
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.foundRobots.collect { devices ->
                    mistyAdapter.submitList(devices)
                    if (devices.isNotEmpty() && scanContainer.visibility == View.VISIBLE) {
                        // Prima Misty trovata: transizione da "scanning" a "select your Misty"
                        scanContainer.visibility = View.GONE
                        tvScanHint.visibility = View.GONE
                        statusTextView.text = "Select your Misty"
                        recyclerView.adapter = mistyAdapter
                        recyclerView.visibility = View.VISIBLE
                    }
                }
            }
        }

        // Reti WiFi disponibili
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.wifiNetworks.collect { networks ->
                    if (networks.isNotEmpty()) {
                        hideConnectionProgress()
                        statusTextView.text = "Select your Wi-Fi network:"
                        wifiAdapter.submitList(networks)
                        recyclerView.adapter = wifiAdapter
                        recyclerView.visibility = View.VISIBLE
                    }
                }
            }
        }

        // Stato della connessione
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.connectionState.collect { state ->
                    handleConnectionState(state)
                }
            }
        }
    }

    private fun handleConnectionState(state: MistyConnectionState) {
        when (state) {
            is MistyConnectionState.Idle -> Unit

            is MistyConnectionState.Connecting -> Unit

            is MistyConnectionState.BluetoothConnected -> {
                statusTextView.text = "Bluetooth connected!"
                lifecycleScope.launch {
                    delay(2000L)
                    statusTextView.text = "Checking networks"
                    viewModel.requestIpAddress()
                }
            }

            is MistyConnectionState.WifiSetupRequired -> {
                // Resetta il flag così il prossimo IpFound potrà navigare di nuovo
                hasNavigatedToControl = false
                showConnectionProgress()
                statusTextView.text = "Misty isn't on Wi-Fi.\nScanning networks"
                viewModel.requestWifiNetworks()
            }

            is MistyConnectionState.IpFound -> {
                currentIp = state.ip
                currentRete = state.network
                if (!hasNavigatedToControl) {
                    hasNavigatedToControl = true
                    startActivity(
                        Intent(this, ControlActivity::class.java)
                            .putExtra(ControlActivity.EXTRA_IP, state.ip)
                            .putExtra(ControlActivity.EXTRA_NETWORK, state.network)
                    )
                }
            }

            is MistyConnectionState.Disconnected -> {
                hideConnectionProgress()
                btnTryAgain.visibility = View.VISIBLE
                statusTextView.text = "Bluetooth connection failed.\nTap Try Again."
            }

            is MistyConnectionState.Error -> {
                hideConnectionProgress()
                btnTryAgain.visibility = View.VISIBLE
                statusTextView.text = state.message
            }
        }
    }

    // -------------------------------------------------------------------------
    // Dialog password Wi-Fi
    // -------------------------------------------------------------------------

    private fun mostraPopupPassword(reteCliccata: String) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_wifi_password, null)
        val titleTextView = dialogView.findViewById<TextView>(R.id.dialogTitle)
        val passwordEditText =
            dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(
                R.id.passwordEditText
            )

        titleTextView.text = reteCliccata

        android.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Connect") { _, _ ->
                val password = passwordEditText.text.toString()
                if (password.length > 64) {
                    Toast.makeText(this, "Error: Password cannot exceed 64 characters.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                recyclerView.visibility = View.GONE
                showConnectionProgress()
                statusTextView.text = "Sending credentials to Misty\nThe robot is restarting its Wi-Fi module.\nPlease wait"
                viewModel.connectToWifi(reteCliccata, password)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun showConnectionProgress() {
        connectionProgressContainer.visibility = View.VISIBLE
    }

    private fun hideConnectionProgress() {
        connectionProgressContainer.visibility = View.GONE
    }

    private fun controllaERichiediPermessi() {
        requestPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }
}
