package com.example.m3u8sniffer
import java.io.Serializable
data class M3U8Item(val url: String, val referer: String = "", val userAgent: String = "") : Serializable