package com.example.mistyapp2.ui.viewmodel

import com.example.mistyapp2.bluetooth.*
import com.example.mistyapp2.command.*
import com.example.mistyapp2.model.*
import com.example.mistyapp2.network.*
import com.example.mistyapp2.repository.*
import com.example.mistyapp2.ui.state.*

// Pattern: Observer — espone StateFlow osservabili da MainActivity e ControlActivity
// Pattern: Command — riceve oggetti MistyCommand e li delega al Repository

import android.app.Application
import android.content.ContentValues
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MistyViewModel(application: Application) : AndroidViewModel(application) {

    private val mistyScanner: MistyScanner = AndroidMistyScanner(application)
    private val repository: MistyRepository = MistyRepositoryImpl(
        MistyRobotManager(AndroidMistyBluetoothConnection(application))
    )

    // Job della coroutine di raccolta dello stream video; la cancellazione chiude il WebSocket
    // e invia automaticamente POST /api/videostreaming/stop via il finally nel Repository.
    private var streamJob: Job? = null

    // Job della coroutine di raccolta dei sensori; la cancellazione chiude il WebSocket /pubsub.
    private var sensorJob: Job? = null

    // IP corrente esposto ai composable che ne hanno bisogno (es. DriveScreen per lo stream video)
    private val _currentIp = MutableStateFlow("")
    val currentIp: StateFlow<String> = _currentIp.asStateFlow()

    // Frame più recente ricevuto dallo stream video (ogni frame = un JPEG decodificato)
    private val _streamFrame = MutableStateFlow<android.graphics.Bitmap?>(null)
    val streamFrame: StateFlow<android.graphics.Bitmap?> = _streamFrame.asStateFlow()

    // -------------------------------------------------------------------------
    // StateFlow pubblici
    // -------------------------------------------------------------------------

    private val _connectionState = MutableStateFlow<MistyConnectionState>(MistyConnectionState.Idle)
    val connectionState: StateFlow<MistyConnectionState> = _connectionState.asStateFlow()

    private val _controlState = MutableStateFlow(MistyControlState())
    val controlState: StateFlow<MistyControlState> = _controlState.asStateFlow()

    private val _foundRobots = MutableStateFlow<List<MistyDevice>>(emptyList())
    val foundRobots: StateFlow<List<MistyDevice>> = _foundRobots.asStateFlow()

    private val _wifiNetworks = MutableStateFlow<List<String>>(emptyList())
    val wifiNetworks: StateFlow<List<String>> = _wifiNetworks.asStateFlow()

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

    // Attende 3s poi controlla ogni 5s, max maxAttempts volte
    fun startIpPolling(maxAttempts: Int = 5) {
        viewModelScope.launch {
            delay(3_000L)
            repeat(maxAttempts) { attempt ->
                repository.getIpAddress().onSuccess { (ip, network) ->
                    if (ip != "0.0.0.0" && ip.isNotBlank()) {
                        _connectionState.value = MistyConnectionState.IpFound(ip, network)
                        return@launch
                    }
                }
                if (attempt < maxAttempts - 1) delay(5_000L)
            }
            if (_connectionState.value !is MistyConnectionState.IpFound) {
                _connectionState.value = MistyConnectionState.Error(
                    "Timeout: Misty non si è connessa al Wi-Fi.\nControlla la password."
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

    // Usato da ControlActivity: inizializza il REST client con l'IP passato via Intent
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
        _controlState.update { it.copy(
            isConnectedToSensors = false,
            bumpSensors          = emptyMap(),
            touchSensors         = emptyMap(),
            isCameraStreaming     = false,
            videoStreamUrl       = "",
            isFlashlightOn       = false,
            runningSkillId       = null
        ) }
    }

    // -------------------------------------------------------------------------
    // Stream video — delegato al Repository tramite Flow
    // -------------------------------------------------------------------------

    fun startCameraStream() {
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            _controlState.update { it.copy(isCameraStreaming = true) }
            repository.startVideoStream().collect { frame ->
                when (frame) {
                    is VideoFrame.Frame -> _streamFrame.value = frame.bitmap
                    is VideoFrame.StreamError -> {
                        _controlState.update { it.copy(
                            isCameraStreaming = false,
                            commandError      = "Stream error: ${frame.message}"
                        ) }
                        _streamFrame.value = null
                    }
                }
            }
            // Il Flow si è chiuso normalmente (Misty ha chiuso il WebSocket)
            _controlState.update { it.copy(isCameraStreaming = false) }
            _streamFrame.value = null
        }
    }

    fun stopCameraStream() {
        // La cancellazione di streamJob innesca awaitClose nel MistySensorManager
        // e il blocco finally nel Repository che invia POST /api/videostreaming/stop
        streamJob?.cancel()
        streamJob = null
        _streamFrame.value = null
        _controlState.update { it.copy(isCameraStreaming = false) }
    }

    // -------------------------------------------------------------------------
    // Comandi REST — ogni metodo crea un Command e lo invia via Repository
    // -------------------------------------------------------------------------

    fun drive(linearVelocity: Float, angularVelocity: Float) =
        sendCommand(DriveCommand(linearVelocity, angularVelocity))

    fun stop() = sendCommand(StopCommand)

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
            _controlState.update { it.copy(runningSkillId = skillId) }
            repository.sendCommand(RunSkillCommand(skillId)).onFailure { e ->
                _controlState.update { it.copy(runningSkillId = null, commandError = e.message) }
            }
        }
    }

    fun cancelSkill(skillId: String) {
        viewModelScope.launch {
            _controlState.update { it.copy(runningSkillId = null) }
            repository.sendCommand(CancelSkillCommand(skillId)).onFailure { e ->
                _controlState.update { it.copy(commandError = e.message) }
            }
        }
    }

    fun cancelAllSkills() {
        viewModelScope.launch {
            _controlState.update { it.copy(runningSkillId = null) }
            repository.sendCommand(CancelAllSkillsCommand).onFailure { e ->
                _controlState.update { it.copy(commandError = e.message) }
            }
        }
    }

    fun speak(text: String, flush: Boolean = true) =
        sendCommand(TextToSpeechCommand(text, flush))

    fun playAudio(fileName: String) = sendCommand(PlayAudioCommand(fileName))

    fun takePicture(fileName: String, displayOnScreen: Boolean = false) =
        sendCommand(TakePictureCommand(fileName, displayOnScreen))

    // Sequenza completa: display â†’ delay â†’ shutter â†’ foto â†’ restore display.
    // Centralizzata nel ViewModel per tenere il timing fuori dalla UI.
    fun takePictureSequence(onResult: (bytes: ByteArray?, error: String?) -> Unit) {
        viewModelScope.launch {
            repository.sendCommand(ChangeDisplayCommand("e_SystemCamera.jpg"))
            delay(1_200L)
            repository.sendCommand(PlayAudioCommand("s_SystemCameraShutter.wav"))
            repository.takeRGBPhoto("misty_capture").fold(
                onSuccess = { bytes ->
                    repository.sendCommand(RunActionCommand("joy"))
                    onResult(bytes, null)
                },
                onFailure = { e ->
                    repository.sendCommand(RunActionCommand("joy"))
                    onResult(null, e.message ?: "Errore scatto foto")
                }
            )
            repository.sendCommand(ChangeDisplayCommand("e_joy.jpg"))
        }
    }

    fun setFlashlight(on: Boolean) {
        sendCommand(SetFlashlightCommand(on))
        _controlState.update { it.copy(isFlashlightOn = on) }
    }

    fun reboot()                           = sendCommand(RebootCommand)
    fun halt()                             = sendCommand(HaltCommand)
    fun disconnectFromWifi(networkId: String) = sendCommand(DisconnectWifiCommand(networkId))

    private fun sendCommand(command: MistyCommand) {
        viewModelScope.launch {
            repository.sendCommand(command).onFailure { e ->
                _controlState.update { it.copy(commandError = e.message) }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Caricamento dati da REST
    // -------------------------------------------------------------------------

    fun loadSkills() {
        viewModelScope.launch {
            _controlState.update { it.copy(isLoadingSkills = true, commandError = null) }
            repository.getSkills().fold(
                onSuccess = { skills ->
                    _controlState.update { it.copy(skills = skills, isLoadingSkills = false) }
                },
                onFailure = { e ->
                    _controlState.update { it.copy(isLoadingSkills = false, commandError = e.message) }
                }
            )
        }
    }

    fun loadImages() {
        viewModelScope.launch {
            _controlState.update { it.copy(isLoadingImages = true, commandError = null) }
            repository.getImages().fold(
                onSuccess = { images ->
                    _controlState.update { it.copy(images = images, isLoadingImages = false) }
                },
                onFailure = { e ->
                    _controlState.update { it.copy(isLoadingImages = false, commandError = e.message) }
                }
            )
        }
    }

    fun loadBattery() {
        viewModelScope.launch {
            repository.getBatteryLevel().fold(
                onSuccess = { level ->
                    _controlState.update { it.copy(batteryLevel = level) }
                },
                onFailure = { /* errori batteria non critici */ }
            )
        }
    }

    fun loadDeviceInfo() {
        viewModelScope.launch {
            repository.getDeviceInfo().fold(
                onSuccess = { (serial, version) ->
                    _controlState.update { it.copy(serialNumber = serial, robotVersion = version) }
                },
                onFailure = { /* info dispositivo non critica */ }
            )
        }
    }

    // Riporta lo stato a WifiSetupRequired per far ripartire la selezione WiFi in MainActivity.
    // Resetta anche wifiNetworks: se le reti erano già state caricate, StateFlow non emetterebbe
    // di nuovo lo stesso valore, impedendo la comparsa della lista.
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

    fun takePictureAndSave(fileName: String, onResult: (success: Boolean, message: String) -> Unit) {
        viewModelScope.launch {
            repository.takePictureBase64(fileName).fold(
                onSuccess = { bytes ->
                    val saved = withContext(Dispatchers.IO) { saveImageToGallery(fileName, bytes) }
                    onResult(saved, if (saved) "Saved to Pictures/MistyApp" else "Failed to save to gallery")
                },
                onFailure = { e ->
                    onResult(false, e.message ?: "Error taking photo")
                }
            )
        }
    }

    fun downloadImageToGallery(fileName: String, onResult: (success: Boolean, message: String) -> Unit) {
        viewModelScope.launch {
            repository.downloadImageBase64(fileName).fold(
                onSuccess = { bytes ->
                    val saved = withContext(Dispatchers.IO) { saveImageToGallery(fileName, bytes) }
                    onResult(saved, if (saved) "Downloaded" else "Failed to save to gallery")
                },
                onFailure = { e ->
                    onResult(false, e.message ?: "Error downloading photo")
                }
            )
        }
    }

    fun takeRGBPhoto(fileName: String, onResult: (ByteArray?, String?) -> Unit) {
        viewModelScope.launch {
            repository.takeRGBPhoto(fileName).fold(
                onSuccess = { bytes -> onResult(bytes, null) },
                onFailure = { e -> onResult(null, e.message ?: "Error taking photo") }
            )
        }
    }

    fun loadActions() {
        viewModelScope.launch {
            _controlState.update { it.copy(isLoadingActions = true) }
            repository.getActions().fold(
                onSuccess = { actions ->
                    _controlState.update { it.copy(actions = actions, isLoadingActions = false) }
                },
                onFailure = { e ->
                    _controlState.update { it.copy(isLoadingActions = false, commandError = e.message) }
                }
            )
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
    // Sensori live — delegati al Repository tramite Flow
    // -------------------------------------------------------------------------

    fun connectSensors() {
        if (_currentIp.value.isBlank()) return
        sensorJob?.cancel()
        sensorJob = viewModelScope.launch {
            _controlState.update { it.copy(isConnectedToSensors = true) }
            repository.startSensorStream().collect { data ->
                when (data) {
                    is SensorData.BumpEvent -> _controlState.update { s ->
                        s.copy(bumpSensors = s.bumpSensors + (data.sensorId to data.isContacted))
                    }
                    is SensorData.TouchEvent -> _controlState.update { s ->
                        s.copy(touchSensors = s.touchSensors + (data.sensorPosition to data.isContacted))
                    }
                    is SensorData.StreamError -> {
                        _controlState.update { it.copy(isConnectedToSensors = false) }
                    }
                }
            }
            // Flow terminato normalmente (WebSocket chiuso dal server)
            _controlState.update { it.copy(isConnectedToSensors = false) }
        }
    }

    fun disconnectSensors() {
        sensorJob?.cancel()
        sensorJob = null
        _controlState.update { it.copy(
            isConnectedToSensors = false,
            bumpSensors          = emptyMap(),
            touchSensors         = emptyMap()
        ) }
    }

    fun clearCommandError() = _controlState.update { it.copy(commandError = null) }

    override fun onCleared() {
        super.onCleared()
        mistyScanner.stopScanning()
        streamJob?.cancel()
        sensorJob?.cancel()
        // close() chiama disconnect() + sensorManager.shutdown() (rilascia il thread pool OkHttp)
        repository.close()
    }
}
