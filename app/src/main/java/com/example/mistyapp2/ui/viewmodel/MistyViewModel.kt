package com.example.mistyapp2.ui.viewmodel

import com.example.mistyapp2.MistyConstants
import com.example.mistyapp2.toUserMessage
import com.example.mistyapp2.bluetooth.*
import com.example.mistyapp2.command.*
import com.example.mistyapp2.model.*
import com.example.mistyapp2.network.*
import com.example.mistyapp2.repository.*
import com.example.mistyapp2.ui.state.*

import android.app.Application
import android.content.ContentValues
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
class MistyViewModel(application: Application) : AndroidViewModel(application) {

    private val mistyScanner: MistyScanner = AndroidMistyScanner(application)
    private val repository: MistyRepository = MistyRepositoryImpl(
        MistyRobotManager(AndroidMistyBluetoothConnection(application))
    )

    private var streamJob: Job? = null
    private var sensorJob: Job? = null

    private var wasStreamingBeforeBackground = false
    private var wasSensorConnectedBeforeBackground = false

    private val _currentIp = MutableStateFlow("")
    val currentIp: StateFlow<String> = _currentIp.asStateFlow()

    private val _streamFrame = MutableStateFlow<android.graphics.Bitmap?>(null)
    val streamFrame: StateFlow<android.graphics.Bitmap?> = _streamFrame.asStateFlow()

    // -------------------------------------------------------------------------
    // StateFlow pubblici — uno per area di dominio
    // -------------------------------------------------------------------------

    private val _connectionState = MutableStateFlow<MistyConnectionState>(MistyConnectionState.Idle)
    val connectionState: StateFlow<MistyConnectionState> = _connectionState.asStateFlow()

    private val _driveState = MutableStateFlow(MistyDriveState())
    val driveState: StateFlow<MistyDriveState> = _driveState.asStateFlow()

    private val _skillsState = MutableStateFlow(MistySkillsState())
    val skillsState: StateFlow<MistySkillsState> = _skillsState.asStateFlow()

    private val _sensorState = MutableStateFlow(MistySensorState())
    val sensorState: StateFlow<MistySensorState> = _sensorState.asStateFlow()

    private val _systemState = MutableStateFlow(MistySystemState())
    val systemState: StateFlow<MistySystemState> = _systemState.asStateFlow()

    private val _commandError = MutableStateFlow<String?>(null)
    val commandError: StateFlow<String?> = _commandError.asStateFlow()

    private val _foundRobots = MutableStateFlow<List<MistyDevice>>(emptyList())
    val foundRobots: StateFlow<List<MistyDevice>> = _foundRobots.asStateFlow()

    private val _wifiNetworks = MutableStateFlow<List<String>>(emptyList())
    val wifiNetworks: StateFlow<List<String>> = _wifiNetworks.asStateFlow()

    private val _driveInput = MutableSharedFlow<Pair<Float, Float>>(
        extraBufferCapacity = 1,
        onBufferOverflow    = BufferOverflow.DROP_OLDEST
    )

    init {
        viewModelScope.launch {
            _driveInput
                .sample(MistyConstants.DRIVE_SAMPLE_INTERVAL_MS.milliseconds)
                .collect { (linear, angular) ->
                    repository.sendCommand(DriveCommand(linear, angular)).onFailure { e ->
                        _commandError.value = e.toUserMessage()
                    }
                }
        }
    }

    // -------------------------------------------------------------------------
    // Lifecycle awareness — stop stream/sensors on background, resume on foreground
    // -------------------------------------------------------------------------

    fun onEnterBackground() {
        wasStreamingBeforeBackground = _driveState.value.isCameraStreaming
        wasSensorConnectedBeforeBackground = _sensorState.value.isConnectedToSensors
        if (wasStreamingBeforeBackground) stopCameraStream()
        if (wasSensorConnectedBeforeBackground) disconnectSensors()
    }

    fun onEnterForeground() {
        if (wasStreamingBeforeBackground) startCameraStream()
        if (wasSensorConnectedBeforeBackground) connectSensors()
    }

    // -------------------------------------------------------------------------
    // Scansione BLE
    // -------------------------------------------------------------------------

    fun startScanning() {
        _foundRobots.value = emptyList()
        mistyScanner.startScanning { device ->
            val current = _foundRobots.value
            if (current.none { it.address == device.address }) {
                _foundRobots.value = current + device
            }
        }
    }

    fun stopScanning() = mistyScanner.stopScanning()

    // -------------------------------------------------------------------------
    // Flusso di connessione
    // -------------------------------------------------------------------------

    fun connectToRobot(address: String) {
        viewModelScope.launch {
            repository.connect(address).collect { state ->
                _connectionState.value = state
            }
        }
    }

    fun requestIpAddress() {
        viewModelScope.launch {
            repository.getIpAddress().fold(
                onSuccess = { (ip, network) ->
                    _connectionState.value = if (ip != "0.0.0.0" && ip.isNotBlank()) {
                        MistyConnectionState.IpFound(ip, network)
                    } else {
                        MistyConnectionState.WifiSetupRequired
                    }
                },
                onFailure = { e ->
                    _connectionState.value = MistyConnectionState.Error(
                        e.message ?: "Errore durante la richiesta IP"
                    )
                }
            )
        }
    }

    fun startIpPolling(maxAttempts: Int = MistyConstants.IP_POLLING_MAX_ATTEMPTS) {
        viewModelScope.launch {
            delay(MistyConstants.IP_POLLING_INITIAL_DELAY_MS)
            repeat(maxAttempts) { attempt ->
                repository.getIpAddress().onSuccess { (ip, network) ->
                    if (ip != "0.0.0.0" && ip.isNotBlank()) {
                        _connectionState.value = MistyConnectionState.IpFound(ip, network)
                        return@launch
                    }
                }
                if (attempt < maxAttempts - 1) delay(MistyConstants.IP_POLLING_INTERVAL_MS)
            }
            if (_connectionState.value !is MistyConnectionState.IpFound) {
                _connectionState.value = MistyConnectionState.Error(
                    "Timeout: Misty non si e' connessa al Wi-Fi.\nControlla la password."
                )
            }
        }
    }

    fun requestWifiNetworks() {
        viewModelScope.launch {
            repository.getWifiNetworks().fold(
                onSuccess = { networks -> _wifiNetworks.value = networks },
                onFailure = { e ->
                    _connectionState.value = MistyConnectionState.Error(
                        e.message ?: "Errore scansione Wi-Fi"
                    )
                }
            )
        }
    }

    fun connectToWifi(ssid: String, password: String) {
        viewModelScope.launch {
            repository.connectToWifi(ssid, password).fold(
                onSuccess = { startIpPolling() },
                onFailure = { e ->
                    _connectionState.value = MistyConnectionState.Error(
                        e.message ?: "Connessione Wi-Fi fallita"
                    )
                }
            )
        }
    }

    fun setIpAddress(ip: String) {
        _currentIp.value = ip
        repository.setIpAddress(ip)
    }

    fun disconnect() {
        mistyScanner.stopScanning()
        streamJob?.cancel(); streamJob = null
        sensorJob?.cancel(); sensorJob  = null
        repository.disconnect()
        _streamFrame.value = null
        _connectionState.value = MistyConnectionState.Idle
        _foundRobots.value = emptyList()
        _wifiNetworks.value = emptyList()
        _driveState.value = MistyDriveState()
        _skillsState.update { it.copy(runningSkillId = null) }
        _sensorState.value = MistySensorState()
    }

    // -------------------------------------------------------------------------
    // Stream video
    // -------------------------------------------------------------------------

    fun startCameraStream() {
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            _driveState.update { it.copy(isCameraStreaming = true) }
            repository.startVideoStream()
                .conflate()
                .collect { frame ->
                    when (frame) {
                        is VideoFrame.Frame -> _streamFrame.value = frame.bitmap
                        is VideoFrame.StreamError -> {
                            _driveState.update { it.copy(isCameraStreaming = false) }
                            _commandError.value = "Stream error: ${frame.message}"
                            _streamFrame.value = null
                        }
                    }
                }
            _driveState.update { it.copy(isCameraStreaming = false) }
            _streamFrame.value = null
        }
    }

    fun stopCameraStream() {
        streamJob?.cancel()
        streamJob = null
        _streamFrame.value = null
        _driveState.update { it.copy(isCameraStreaming = false) }
    }

    // -------------------------------------------------------------------------
    // Comandi REST
    // -------------------------------------------------------------------------

    fun drive(linearVelocity: Float, angularVelocity: Float) {
        _driveInput.tryEmit(Pair(linearVelocity, angularVelocity))
    }

    fun stop() {
        viewModelScope.launch {
            for (attempt in 1..MistyConstants.STOP_RETRY_MAX_ATTEMPTS) {
                val result = repository.sendCommand(StopCommand)
                if (result.isSuccess) return@launch
                delay(MistyConstants.STOP_RETRY_DELAY_MS)
            }
            _commandError.value = "Stop command failed"
        }
    }

    fun moveHead(pitch: Float, roll: Float, yaw: Float, velocity: Int = 70) =
        sendCommand(MoveHeadCommand(pitch, roll, yaw, velocity))

    fun moveArm(arm: ArmSide, position: Float, velocity: Int = 70) =
        sendCommand(MoveArmCommand(arm, position, velocity))

    fun changeLED(red: Int, green: Int, blue: Int) =
        sendCommand(ChangeLEDCommand(red, green, blue))

    fun changeDisplay(imageName: String) =
        sendCommand(ChangeDisplayCommand(imageName))

    fun runSkill(skillId: String) {
        viewModelScope.launch {
            _skillsState.update { it.copy(runningSkillId = skillId) }
            repository.sendCommand(RunSkillCommand(skillId)).onFailure { e ->
                _skillsState.update { it.copy(runningSkillId = null) }
                _commandError.value = e.toUserMessage()
            }
        }
    }

    fun cancelSkill(skillId: String) {
        viewModelScope.launch {
            _skillsState.update { it.copy(runningSkillId = null) }
            repository.sendCommand(CancelSkillCommand(skillId)).onFailure { e ->
                _commandError.value = e.toUserMessage()
            }
        }
    }

    fun cancelAllSkills() {
        viewModelScope.launch {
            _skillsState.update { it.copy(runningSkillId = null) }
            repository.sendCommand(CancelAllSkillsCommand).onFailure { e ->
                _commandError.value = e.toUserMessage()
            }
        }
    }

    fun speak(text: String, flush: Boolean = true) =
        sendCommand(TextToSpeechCommand(text, flush))

    fun playAudio(fileName: String) = sendCommand(PlayAudioCommand(fileName))

    fun takePictureSequence(onResult: (bytes: ByteArray?, error: String?) -> Unit) {
        viewModelScope.launch {
            repository.sendCommand(ChangeDisplayCommand("e_SystemCamera.jpg"))
            delay(MistyConstants.CAMERA_SHUTTER_DELAY_MS)
            repository.sendCommand(PlayAudioCommand("s_SystemCameraShutter.wav"))
            repository.takeRGBPhoto("misty_capture").fold(
                onSuccess = { bytes ->
                    repository.sendCommand(RunActionCommand("joy"))
                    onResult(bytes, null)
                },
                onFailure = { e ->
                    repository.sendCommand(RunActionCommand("joy"))
                    onResult(null, e.toUserMessage())
                }
            )
            repository.sendCommand(ChangeDisplayCommand("e_joy.jpg"))
        }
    }

    fun setFlashlight(on: Boolean) {
        sendCommand(SetFlashlightCommand(on))
        _driveState.update { it.copy(isFlashlightOn = on) }
    }

    fun reboot()                              = sendCommand(RebootCommand)
    fun halt()                                = sendCommand(HaltCommand)
    fun disconnectFromWifi(networkId: String) = sendCommand(DisconnectWifiCommand(networkId))

    private fun sendCommand(command: MistyCommand) {
        viewModelScope.launch {
            repository.sendCommand(command).onFailure { e ->
                _commandError.value = e.toUserMessage()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Caricamento dati da REST
    // -------------------------------------------------------------------------

    fun loadSkills() {
        viewModelScope.launch {
            _skillsState.update { it.copy(isLoadingSkills = true) }
            _commandError.value = null
            repository.getSkills().fold(
                onSuccess = { skills ->
                    _skillsState.update { it.copy(skills = skills, isLoadingSkills = false) }
                },
                onFailure = { e ->
                    _skillsState.update { it.copy(isLoadingSkills = false) }
                    _commandError.value = e.toUserMessage()
                }
            )
        }
    }

    fun loadBattery() {
        viewModelScope.launch {
            repository.getBatteryLevel().fold(
                onSuccess = { level ->
                    _systemState.update { it.copy(batteryLevel = level) }
                },
                onFailure = { /* battery errors are non-critical */ }
            )
        }
    }

    fun loadDeviceInfo() {
        viewModelScope.launch {
            repository.getDeviceInfo().fold(
                onSuccess = { (serial, version) ->
                    _systemState.update { it.copy(serialNumber = serial, robotVersion = version) }
                },
                onFailure = { /* device info is non-critical */ }
            )
        }
    }

    fun showWifiSetup() {
        _wifiNetworks.value = emptyList()
        _connectionState.value = MistyConnectionState.WifiSetupRequired
    }

    // -------------------------------------------------------------------------
    // Salvataggio foto sul telefono
    // -------------------------------------------------------------------------

    fun savePhotoToGallery(fileName: String, bytes: ByteArray, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { saveImageToGallery(fileName, bytes) }
            onResult(saved, if (saved) "Saved to Pictures/MistyApp" else "Failed to save to gallery")
        }
    }

    fun runAction(name: String) = sendCommand(RunActionCommand(name))

    private fun saveImageToGallery(fileName: String, bytes: ByteArray): Boolean {
        return try {
            val context = getApplication<Application>().applicationContext
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MistyApp")
            }
            val uri = context.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            )
            uri?.let { u ->
                context.contentResolver.openOutputStream(u)?.use { it.write(bytes) }
                true
            } ?: false
        } catch (e: Exception) {
            Log.e("MistyViewModel", "Errore salvataggio immagine in galleria", e)
            false
        }
    }

    // -------------------------------------------------------------------------
    // Sensori live
    // -------------------------------------------------------------------------

    fun connectSensors() {
        if (_currentIp.value.isBlank()) return
        sensorJob?.cancel()
        sensorJob = viewModelScope.launch {
            _sensorState.update { it.copy(isConnectedToSensors = true) }
            repository.startSensorStream().collect { data ->
                when (data) {
                    is SensorData.BumpEvent -> _sensorState.update { s ->
                        s.copy(bumpSensors = s.bumpSensors + (data.sensorId to data.isContacted))
                    }
                    is SensorData.TouchEvent -> _sensorState.update { s ->
                        s.copy(touchSensors = s.touchSensors + (data.sensorPosition to data.isContacted))
                    }
                    is SensorData.StreamError -> {
                        _sensorState.update { it.copy(isConnectedToSensors = false) }
                    }
                }
            }
            _sensorState.update { it.copy(isConnectedToSensors = false) }
        }
    }

    fun disconnectSensors() {
        sensorJob?.cancel()
        sensorJob = null
        _sensorState.value = MistySensorState()
    }

    fun clearCommandError() { _commandError.value = null }

    override fun onCleared() {
        super.onCleared()
        mistyScanner.stopScanning()
        streamJob?.cancel()
        sensorJob?.cancel()
        repository.close()
    }
}