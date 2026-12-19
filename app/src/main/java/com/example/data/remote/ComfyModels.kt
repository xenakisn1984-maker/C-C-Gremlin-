package com.example.data.remote

data class GpuDeviceStats(
    val name: String,
    val type: String,
    val vramTotalMb: Int,
    val vramFreeMb: Int
)

data class SystemStats(
    val comfyuiVersion: String,
    val pythonVersion: String,
    val pytorchVersion: String,
    val devices: List<GpuDeviceStats>
)

data class NodeInputSpec(
    val name: String,
    val type: String,
    val isRequired: Boolean,
    val defaultValue: String = "",
    val options: List<String> = emptyList()
)

data class NodeDefinition(
    val classType: String,
    val displayName: String,
    val category: String,
    val description: String = "",
    val inputs: List<NodeInputSpec> = emptyList(),
    val outputs: List<String> = emptyList()
)

data class ServerCapabilities(
    val checkpoints: List<String> = emptyList(),
    val unets: List<String> = emptyList(),
    val ggufUnets: List<String> = emptyList(),
    val loras: List<String> = emptyList(),
    val vaes: List<String> = emptyList(),
    val clips: List<String> = emptyList(),
    val clipTypes: List<String> = emptyList(),
    val weightDtypes: List<String> = emptyList(),
    val controlnets: List<String> = emptyList(),
    val upscaleModels: List<String> = emptyList(),
    val samplers: List<String> = DEFAULT_SAMPLERS,
    val schedulers: List<String> = DEFAULT_SCHEDULERS,
    val cachedInputImages: List<String> = emptyList(),
    val availableNodeClasses: Set<String> = emptySet(),
    val nodeCatalog: List<NodeDefinition> = emptyList()
) {
    companion object {
        val DEFAULT_SAMPLERS = listOf(
            "euler", "euler_ancestral", "heun", "dpm_2", "dpm_2_ancestral",
            "lms", "dpmpp_2s_ancestral", "dpmpp_sde", "dpmpp_2m",
            "dpmpp_2m_sde", "dpmpp_3m_sde", "ddim", "uni_pc", "lcm"
        )
        val DEFAULT_SCHEDULERS = listOf(
            "normal", "karras", "exponential", "sgm_uniform", "simple", "ddim_uniform", "beta"
        )
    }
}

data class QueueJob(
    val number: Int,
    val promptId: String,
    val isRunning: Boolean,
    val summary: String
)

data class QueueState(
    val running: List<QueueJob> = emptyList(),
    val pending: List<QueueJob> = emptyList()
) {
    val totalCount: Int get() = running.size + pending.size
}

data class ExecutionProgress(
    val isRunning: Boolean = false,
    val promptId: String = "",
    val currentNodeId: String = "",
    val currentNodeTitle: String = "",
    val step: Int = 0,
    val maxSteps: Int = 0,
    val statusMessage: String = "Idle",
    val previewBytes: ByteArray? = null
)

data class LoraStackItem(
    val id: String,
    val loraName: String,
    val modelStrength: Float = 0.85f,
    val clipStrength: Float = 0.85f,
    val enabled: Boolean = true
)

data class GeneratedOutputFile(
    val filename: String,
    val subfolder: String,
    val type: String,
    val isVideo: Boolean
)

sealed class ComfyWsEvent {
    data class Status(val queueRemaining: Int) : ComfyWsEvent()
    data class Executing(val promptId: String, val nodeId: String?) : ComfyWsEvent()
    data class Progress(val promptId: String, val value: Int, val max: Int) : ComfyWsEvent()
    data class Executed(val promptId: String, val nodeId: String, val outputs: List<GeneratedOutputFile>) : ComfyWsEvent()
    data class ExecutionError(val promptId: String, val message: String) : ComfyWsEvent()
    data class PreviewFrame(val bytes: ByteArray) : ComfyWsEvent()
    data class ConnectionState(val connected: Boolean, val error: String? = null) : ComfyWsEvent()
}
