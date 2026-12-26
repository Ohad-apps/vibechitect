package com.ohadapps.vibechitect.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.projectFromJson
import com.ohadapps.vibechitect.core.toJson
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ProjectMeta(val id: String, val name: String, val updatedAt: Long)
data class VersionMeta(val fileName: String, val label: String, val createdAt: Long)

class ProjectStore(private val context: Context) {
    private val dir: File get() = File(context.filesDir, "projects").apply { mkdirs() }
    private fun file(id: String) = File(dir, "$id.json")
    private fun versionsDir(id: String) = File(dir, "$id-versions").apply { mkdirs() }

    fun save(project: Project) {
        val tmp = File(dir, "${project.id}.tmp")
        tmp.writeText(project.toJson())
        tmp.renameTo(file(project.id))
        context.getSharedPreferences("archivibe", Context.MODE_PRIVATE)
            .edit().putString("lastProjectId", project.id).apply()
    }

    fun load(id: String): Project? = runCatching {
        val f = file(id); if (!f.exists()) null else projectFromJson(f.readText())
    }.getOrNull()

    fun lastProject(): Project? {
        val id = context.getSharedPreferences("archivibe", Context.MODE_PRIVATE)
            .getString("lastProjectId", null) ?: return null
        return load(id)
    }

    fun list(): List<ProjectMeta> = dir.listFiles { f -> f.extension == "json" }
        ?.mapNotNull { f -> runCatching { val p = projectFromJson(f.readText()); ProjectMeta(p.id, p.name, p.updatedAt) }.getOrNull() }
        ?.sortedByDescending { it.updatedAt } ?: emptyList()

    fun delete(id: String) { file(id).delete(); versionsDir(id).deleteRecursively() }

    fun saveVersion(project: Project, label: String): VersionMeta {
        val now = System.currentTimeMillis()
        val safe = label.ifBlank { "Version" }.replace(Regex("[^A-Za-z0-9 _-]"), "").take(40)
        val name = "$now-$safe.json"
        File(versionsDir(project.id), name).writeText(project.toJson())
        return VersionMeta(name, safe, now)
    }

    fun versions(projectId: String): List<VersionMeta> =
        versionsDir(projectId).listFiles { f -> f.extension == "json" }
            ?.map { f ->
                val ts = f.name.substringBefore('-').toLongOrNull() ?: f.lastModified()
                VersionMeta(f.name, f.name.substringAfter('-').removeSuffix(".json"), ts)
            }?.sortedByDescending { it.createdAt } ?: emptyList()

    fun loadVersion(projectId: String, fileName: String): Project? = runCatching {
        projectFromJson(File(versionsDir(projectId), fileName).readText())
    }.getOrNull()
}

/** API key encrypted with an Android Keystore AES-GCM key. Never stored in plain text. */
class SecureSettings(private val context: Context) {
    private val prefs get() = context.getSharedPreferences("archivibe-secure", Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun saveApiKey(key: String) {
        if (key.isBlank()) { prefs.edit().remove("apiKey").apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val data = cipher.iv + cipher.doFinal(key.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("apiKey", Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    fun apiKey(): String {
        val stored = prefs.getString("apiKey", null) ?: return ""
        return runCatching {
            val data = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, data.copyOfRange(0, 12)))
            String(cipher.doFinal(data.copyOfRange(12, data.size)), Charsets.UTF_8)
        }.getOrDefault("")
    }

    var model: String
        get() = prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) { prefs.edit().putString("model", v).apply() }

    var darkTheme: Boolean
        get() = prefs.getBoolean("dark", false)
        set(v) { prefs.edit().putBoolean("dark", v).apply() }

    companion object {
        private const val ALIAS = "archivibe-api-key"
        const val DEFAULT_MODEL = "nvidia/nemotron-3.5-super-vl-120b-a12b"
    }
}
