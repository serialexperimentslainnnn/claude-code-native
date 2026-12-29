package dev.lain.claudejb.model.settings

import com.intellij.ide.util.PropertiesComponent

object LumoPrefs {

    private const val PATH_KEY = "dev.lain.claudejb.lumoPath"

    private const val BACKEND_KEY = "dev.lain.claudejb.lumoBackend"

    var path: String
        get() = PropertiesComponent.getInstance().getValue(PATH_KEY).orEmpty()
        set(value) = PropertiesComponent.getInstance().setValue(PATH_KEY, value.trim(), "")

    var backend: LumoBackend
        get() = LumoBackend.fromId(PropertiesComponent.getInstance().getValue(BACKEND_KEY))
        set(value) = PropertiesComponent.getInstance().setValue(BACKEND_KEY, value.id, LumoBackend.DEFAULT.id)
}
