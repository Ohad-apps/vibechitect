package com.ohadapps.vibechitect.data

import android.content.Context
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.projectFromJson
import com.ohadapps.vibechitect.core.toJson
import java.io.File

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

/** Local preferences only. The app has no account, key or network use. */
class AppSettings(private val context: Context) {
    private val prefs get() = context.getSharedPreferences("vibechitect", Context.MODE_PRIVATE)

    var darkTheme: Boolean
        get() = prefs.getBoolean("dark", false)
        set(v) { prefs.edit().putBoolean("dark", v).apply() }
}
