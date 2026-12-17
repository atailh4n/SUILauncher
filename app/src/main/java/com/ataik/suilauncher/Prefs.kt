package com.ataik.suilauncher

import android.content.ComponentName
import android.content.Context

/**
 * Persistent launcher state.
 *
 * Lists are stored as newline-separated component keys; folder membership is
 * encoded as one string per folder plus a newline-separated folder order. The
 * format is deliberately tiny and versionless: a launcher's settings must stay
 * readable and stable across releases.
 */
object Prefs {
    const val MAX_PINNED_APPS = 5

    private const val FILE = "sui-launcher"
    private const val KEY_ACCENT = "accent"
    private const val KEY_WALLPAPER = "wallpaper"
    private const val KEY_THEME_MODE = "theme_mode" // 0: System, 1: Dark, 2: Light
    private const val KEY_RENDER_MODE = "render_mode" // 0: Auto, 1: Hardware, 2: Software
    private const val KEY_ANIMATION_MODE = "animation_mode" // 0: Windmill, 1: None, 2: Blending fade
    private const val KEY_PINS = "pins"
    private const val KEY_FOLDER_ORDER = "folder_order"
    private const val FOLDER_PREFIX = "folder:"

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun decodeList(raw: String?): List<String> =
        raw.orEmpty().split('\n').filter { it.isNotBlank() }

    private fun encodeList(values: Iterable<String>): String =
        values.joinToString("\n")

    // ---- Appearance ---------------------------------------------------------

    /** `0` selects the primary accent, `1` the alternate. */
    fun accent(context: Context): Int = prefs(context).getInt(KEY_ACCENT, 0)

    fun setAccent(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_ACCENT, value).apply()
    }

    fun wallpaper(context: Context): Boolean = prefs(context).getBoolean(KEY_WALLPAPER, true)

    fun setWallpaper(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_WALLPAPER, value).apply()
    }

    fun themeMode(context: Context): Int = prefs(context).getInt(KEY_THEME_MODE, 0)

    fun setThemeMode(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_THEME_MODE, value).apply()
    }

    fun renderMode(context: Context): Int = prefs(context).getInt(KEY_RENDER_MODE, 0)

    fun setRenderMode(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_RENDER_MODE, value).apply()
    }

    fun animationMode(context: Context): Int = prefs(context).getInt(KEY_ANIMATION_MODE, 0)

    fun setAnimationMode(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_ANIMATION_MODE, value).apply()
    }

    // ---- Pinned apps --------------------------------------------------------

    /** Component keys in display order, oldest first. */
    fun pins(context: Context): List<String> = decodeList(prefs(context).getString(KEY_PINS, ""))

    private fun setPins(context: Context, pins: List<String>) {
        prefs(context).edit().putString(KEY_PINS, encodeList(pins)).apply()
    }

    fun isPinned(context: Context, component: ComponentName): Boolean =
        component.storageKey() in pins(context)

    /**
     * Toggles [component] and returns `true` when it is pinned afterward.
     * Pinning is a small FIFO queue: the oldest pin is evicted at [MAX_PINNED_APPS].
     */
    fun togglePin(context: Context, component: ComponentName): Boolean {
        val key = component.storageKey()
        val current = pins(context).toMutableList()
        val nowPinned = if (current.remove(key)) {
            false
        } else {
            if (current.size >= MAX_PINNED_APPS) current.removeAt(0)
            current.add(key)
            true
        }
        setPins(context, current)
        return nowPinned
    }

    // ---- Folders ------------------------------------------------------------

    /** Folder name to member component keys, in the user's folder order. */
    fun folders(context: Context): LinkedHashMap<String, MutableList<String>> {
        val prefs = prefs(context)
        val order = decodeList(prefs.getString(KEY_FOLDER_ORDER, ""))
        val folders = LinkedHashMap<String, MutableList<String>>(order.size)
        for (name in order) {
            folders[name] = decodeList(prefs.getString(FOLDER_PREFIX + name, "")).toMutableList()
        }
        return folders
    }

    private fun saveFolders(context: Context, folders: Map<String, List<String>>) {
        val editor = prefs(context).edit()
        editor.putString(KEY_FOLDER_ORDER, encodeList(folders.keys))
        for ((name, members) in folders) {
            editor.putString(FOLDER_PREFIX + name, encodeList(members))
        }
        editor.apply()
    }

    fun folderOf(context: Context, component: ComponentName): String? {
        val key = component.storageKey()
        return folders(context).entries.firstOrNull { key in it.value }?.key
    }

    fun uniqueFolderName(context: Context): String {
        val existing = folders(context).keys
        var index = 1
        while (context.getString(R.string.folder_default_name, index) in existing) index++
        return context.getString(R.string.folder_default_name, index)
    }

    fun createFolder(context: Context, component: ComponentName): String {
        val folders = folders(context)
        val name = uniqueFolderName(context)
        folders[name] = mutableListOf(component.storageKey())
        saveFolders(context, folders)
        return name
    }

    /**
     * Moves [component] into [folder], removing it from any previous folder
     * first. The target folder is created if it does not exist yet.
     */
    fun moveToFolder(context: Context, component: ComponentName, folder: String) {
        val folders = folders(context)
        val key = component.storageKey()
        for (members in folders.values) members.remove(key)
        folders.getOrPut(folder) { mutableListOf() }.add(key)
        saveFolders(context, folders)
    }

    fun removeFromFolder(context: Context, component: ComponentName) {
        val folders = folders(context)
        val key = component.storageKey()
        for (members in folders.values) members.remove(key)
        saveFolders(context, folders)
    }

    /** Returns `false` for empty, unchanged or duplicate names. */
    fun renameFolder(context: Context, oldName: String, newName: String): Boolean {
        val cleaned = newName.trim()
        if (cleaned.isEmpty() || cleaned == oldName) return false

        val folders = folders(context)
        if (oldName !in folders || cleaned in folders) return false

        val renamed = LinkedHashMap<String, MutableList<String>>(folders.size)
        for ((name, members) in folders) {
            renamed[if (name == oldName) cleaned else name] = members
        }
        saveFolders(context, renamed)
        prefs(context).edit().remove(FOLDER_PREFIX + oldName).apply()
        return true
    }

    fun deleteFolder(context: Context, folder: String) {
        val folders = folders(context)
        folders.remove(folder)
        saveFolders(context, folders)
        prefs(context).edit().remove(FOLDER_PREFIX + folder).apply()
    }
}
