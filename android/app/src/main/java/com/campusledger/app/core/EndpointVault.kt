package com.campusledger.app.core

import com.campusledger.app.BuildConfig

/**
 * 基础端点隐藏工具：编译期在 Gradle 中将后端地址用滚动 XOR 掩码拆分为十六进制密文写入 BuildConfig，
 * 运行时按需还原到内存，避免 APK / classes.dex 中直接出现明文域名或地址。
 */
object EndpointVault {

    private const val POS_MULTIPLIER = 31
    private const val POS_BIAS = 0x5A

    /** 当前构建包内置的默认后端地址（运行时还原并缓存于内存） */
    val defaultBaseUrl: String by lazy {
        decode(BuildConfig.API_EP_PAYLOAD, BuildConfig.API_EP_MASK)
    }

    /** 使用与构建脚本一致的滚动掩码算法还原字符串 */
    fun decode(payloadHex: String, maskHex: String): String {
        if (payloadHex.isBlank() || maskHex.isBlank()) return ""
        val payload = hexToBytes(payloadHex) ?: return ""
        val mask = hexToBytes(maskHex) ?: return ""
        if (payload.isEmpty() || mask.isEmpty()) return ""

        val plain = ByteArray(payload.size) { index ->
            val keyByte = mask[index % mask.size].toInt() and 0xFF
            val rolling = (index * POS_MULTIPLIER + POS_BIAS) and 0xFF
            ((payload[index].toInt() and 0xFF) xor keyByte xor rolling).toByte()
        }
        return plain.toString(Charsets.UTF_8)
    }

    /** 与 Gradle 构建脚本等价的编码器（供 JVM 单元测试验证往返一致性） */
    internal fun encode(plain: String, maskBytes: ByteArray): String {
        val raw = plain.toByteArray(Charsets.UTF_8)
        if (raw.isEmpty() || maskBytes.isEmpty()) return ""
        val out = ByteArray(raw.size) { index ->
            val keyByte = maskBytes[index % maskBytes.size].toInt() and 0xFF
            val rolling = (index * POS_MULTIPLIER + POS_BIAS) and 0xFF
            ((raw[index].toInt() and 0xFF) xor keyByte xor rolling).toByte()
        }
        return out.joinToString("") { "%02x".format(it) }
    }

    private fun hexToBytes(hex: String): ByteArray? {
        val cleaned = hex.trim()
        if (cleaned.length % 2 != 0) return null
        val out = ByteArray(cleaned.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(cleaned[i * 2], 16)
            val lo = Character.digit(cleaned[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}
