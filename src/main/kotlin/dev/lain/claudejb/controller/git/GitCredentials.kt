package dev.lain.claudejb.controller.git

import com.intellij.openapi.project.Project

interface GitCredentials {

    fun storedPassword(project: Project, url: String): String?
}
