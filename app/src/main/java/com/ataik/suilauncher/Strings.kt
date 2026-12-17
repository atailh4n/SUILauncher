package com.ataik.suilauncher

import android.content.res.Resources
import java.util.Locale

/** Every user-visible label, read once and upper-cased for the mono type. */
class Strings(private val res: Resources, private val locale: Locale) {
    private fun id(stringRes: Int): String = res.getString(stringRes).uppercase(locale)
    private fun raw(stringRes: Int): String = res.getString(stringRes)

    val brand = id(R.string.brand)
    val homeApps = id(R.string.home_apps)
    val drawerTitle = id(R.string.drawer_title)
    val jumpTitle = id(R.string.drawer_jump)
    val appName = raw(R.string.app_name)
    val settingsTitle = id(R.string.settings_title)
    val settingsAccent = id(R.string.settings_accent)
    val settingsRed = id(R.string.settings_red)
    val settingsOrange = id(R.string.settings_orange)
    val settingsWallpaper = id(R.string.settings_wallpaper)
    val wallpaperSystem = id(R.string.settings_wallpaper_system)
    val wallpaperPaper = id(R.string.settings_wallpaper_paper)
    val settingsTheme = id(R.string.settings_theme)
    val settingsThemeSystem = id(R.string.settings_theme_system)
    val settingsThemeDark = id(R.string.settings_theme_dark)
    val settingsThemeLight = id(R.string.settings_theme_light)
    val settingsRendering = id(R.string.settings_rendering)
    val settingsRenderingAuto = id(R.string.settings_rendering_auto)
    val settingsRenderingHardware = id(R.string.settings_rendering_hardware)
    val settingsRenderingSoftware = id(R.string.settings_rendering_software)
    val settingsAnimation = id(R.string.settings_animation)
    val settingsAnimationWindmill = id(R.string.settings_animation_windmill)
    val settingsAnimationNone = id(R.string.settings_animation_none)
    val settingsAnimationFade = id(R.string.settings_animation_fade)
    val foldersTitle = id(R.string.folders_title)
    val searchHint = id(R.string.search_hint)
    val pinHint = id(R.string.pin_hint)
    val folderPickTitle = id(R.string.folder_pick_title)
    val actionPin = id(R.string.action_pin)
    val actionUnpin = id(R.string.action_unpin)
    val actionFolder = id(R.string.action_folder)
    val actionAppInfo = id(R.string.action_app_info)
    val actionUninstall = id(R.string.action_uninstall)
    val actionRemoveFolder = id(R.string.action_remove_folder)
    val actionDeleteFolder = id(R.string.action_delete_folder)
    val actionNewFolder = id(R.string.action_new_folder)
    val actionPickFolder = id(R.string.action_pick_folder)
    val actionRenameFolder = id(R.string.action_rename_folder)
    val renameHint = id(R.string.rename_hint)
    val aboutTitle = id(R.string.settings_about)
    val aboutTagline = raw(R.string.about_tagline)

    fun drawerCount(count: Int): String =
        res.getQuantityString(R.plurals.drawer_count, count, count).uppercase(locale)

    fun folderCount(count: Int): String =
        res.getQuantityString(R.plurals.folder_count, count, count)

    fun version(version: String): String =
        res.getString(R.string.about_version, version).uppercase(locale)

    fun searchEmpty(): String = res.getString(R.string.search_empty).uppercase(locale)
}
