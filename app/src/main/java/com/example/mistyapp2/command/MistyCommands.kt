package com.example.mistyapp2.command

// Pattern: Command — implementazioni concrete dei comandi REST verso Misty.
// Classi parametrizzate â†’ data class; singleton senza parametri â†’ object.

// --- MOVIMENTO ---

data class DriveCommand(
    val linearVelocity: Float,
    val angularVelocity: Float
) : MistyCommand {
    override val endpoint = "api/drive"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>(
        "LinearVelocity" to linearVelocity,
        "AngularVelocity" to angularVelocity
    )
}

object StopCommand : MistyCommand {
    override val endpoint = "api/drive/stop"
    override val method = HttpMethod.POST
    override fun toBody() = emptyMap<String, Any>()
}

// --- TESTA E BRACCIA ---

data class MoveHeadCommand(
    val pitch: Float,
    val roll: Float,
    val yaw: Float,
    val velocity: Int = 70
) : MistyCommand {
    override val endpoint = "api/head"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>(
        "Pitch" to pitch,
        "Roll" to roll,
        "Yaw" to yaw,
        "Velocity" to velocity
    )
}

data class MoveArmCommand(
    val arm: ArmSide,
    val position: Float,
    val velocity: Int = 70
) : MistyCommand {
    override val endpoint = "api/arms"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>(
        "Arm" to arm.name.lowercase(),
        "Position" to position,
        "Velocity" to velocity
    )
}

// --- DISPLAY E LED ---

data class ChangeLEDCommand(
    val red: Int,
    val green: Int,
    val blue: Int
) : MistyCommand {
    override val endpoint = "api/led"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>(
        "Red" to red,
        "Green" to green,
        "Blue" to blue
    )
}

data class ChangeDisplayCommand(
    val imageName: String
) : MistyCommand {
    override val endpoint = "api/images/display"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>("FileName" to imageName)
}

// --- SKILL ---

data class RunSkillCommand(
    val skillId: String
) : MistyCommand {
    override val endpoint = "api/skills/start"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>("UniqueId" to skillId)
}

data class CancelSkillCommand(
    val skillId: String
) : MistyCommand {
    override val endpoint = "api/skills/cancel"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>("Skill" to skillId)
}

object CancelAllSkillsCommand : MistyCommand {
    override val endpoint = "api/skills/cancel"
    override val method = HttpMethod.POST
    override fun toBody() = emptyMap<String, Any>()
}

// --- AUDIO ---

data class TextToSpeechCommand(
    val text: String,
    val flush: Boolean = true
) : MistyCommand {
    override val endpoint = "api/tts/speak"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>(
        "Text" to text,
        "Flush" to flush
    )
}

data class PlayAudioCommand(val fileName: String, val volume: Int = 100) : MistyCommand {
    override val endpoint = "api/audio/play"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>("FileName" to fileName, "Volume" to volume)
}

// --- QUERY (GET) ---

// I parametri di TakePictureCommand vengono restituiti da toBody() e usati
// come query string dal RestClient (le GET non hanno corpo JSON)
data class TakePictureCommand(
    val fileName: String,
    val displayOnScreen: Boolean = false
) : MistyCommand {
    override val endpoint = "api/cameras/take-picture"
    override val method = HttpMethod.GET
    override fun toBody() = mapOf<String, Any>(
        "FileName" to fileName,
        "DisplayOnScreen" to displayOnScreen
    )
}

object GetSkillsQuery : MistyCommand {
    override val endpoint = "api/skills"
    override val method = HttpMethod.GET
    override fun toBody() = emptyMap<String, Any>()
}

object GetImagesQuery : MistyCommand {
    override val endpoint = "api/images/list"
    override val method = HttpMethod.GET
    override fun toBody() = emptyMap<String, Any>()
}

object GetBatteryQuery : MistyCommand {
    override val endpoint = "api/battery"
    override val method = HttpMethod.GET
    override fun toBody() = emptyMap<String, Any>()
}

object GetDeviceInfoQuery : MistyCommand {
    override val endpoint = "api/device"
    override val method = HttpMethod.GET
    override fun toBody() = emptyMap<String, Any>()
}

// --- SISTEMA ---

object RebootCommand : MistyCommand {
    override val endpoint = "api/reboot"
    override val method = HttpMethod.POST
    override fun toBody() = emptyMap<String, Any>()
}

object HaltCommand : MistyCommand {
    override val endpoint = "api/halt"
    override val method = HttpMethod.POST
    override fun toBody() = emptyMap<String, Any>()
}

data class DisconnectWifiCommand(val networkId: String) : MistyCommand {
    override val endpoint = "api/networks"
    override val method = HttpMethod.DELETE
    override fun toBody() = mapOf<String, Any>("NetworkId" to networkId)
}

// --- CAMERA / VIDEO ---

// POST /api/videostreaming/start — avvia lo stream WebSocket binario; porta deve essere 1024-65535
// Misty richiede i parametri sia come query string che nel body JSON (testato nel browser)
data class StartVideoStreamCommand(val port: Int = 5678) : MistyCommand {
    override val endpoint = "api/videostreaming/start?port=$port&rotation=90&width=0&height=0&quality=100&overlay=false"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>(
        "port"     to port,
        "rotation" to 90,
        "width"    to 0,
        "height"   to 0,
        "quality"  to 100,
        "overlay"  to false
    )
}

object StopVideoStreamCommand : MistyCommand {
    override val endpoint = "api/videostreaming/stop"
    override val method = HttpMethod.POST
    override fun toBody() = emptyMap<String, Any>()
}

// GET /api/images?FileName=name&Base64=true — scarica un'immagine esistente come base64
data class GetImageBase64Query(val fileName: String) : MistyCommand {
    override val endpoint = "api/images"
    override val method = HttpMethod.GET
    override fun toBody() = mapOf<String, Any>("FileName" to fileName, "Base64" to true)
}

// GET /api/cameras/rgb — scatta foto RGB e restituisce base64 (non mostrata sullo schermo di Misty)
data class TakeRGBPhotoCommand(val fileName: String) : MistyCommand {
    override val endpoint = "api/cameras/rgb"
    override val method = HttpMethod.GET
    override fun toBody() = mapOf<String, Any>(
        "base64"            to true,
        "fileName"          to fileName,
        "displayOnScreen"   to false,
        "overwriteExisting" to true
    )
}

// Include Base64=true per ricevere i byte dell'immagine nella risposta JSON
data class TakePictureBase64Query(val fileName: String) : MistyCommand {
    override val endpoint = "api/cameras/take-picture"
    override val method = HttpMethod.GET
    override fun toBody() = mapOf<String, Any>(
        "FileName"        to fileName,
        "DisplayOnScreen" to false,
        "Base64"          to true
    )
}

// --- ACTIONS ---

object GetActionsQuery : MistyCommand {
    override val endpoint = "api/actions"
    override val method = HttpMethod.GET
    override fun toBody() = emptyMap<String, Any>()
}

// POST /api/actions/start — esegue un'azione per nome (es. "hug", "hi")
data class RunActionCommand(val name: String) : MistyCommand {
    override val endpoint = "api/actions/start"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>("name" to name, "useVisionData" to false)
}

// --- FLASHLIGHT ---

data class SetFlashlightCommand(val on: Boolean) : MistyCommand {
    override val endpoint = "api/flashlight"
    override val method = HttpMethod.POST
    override fun toBody() = mapOf<String, Any>("On" to on)
}
