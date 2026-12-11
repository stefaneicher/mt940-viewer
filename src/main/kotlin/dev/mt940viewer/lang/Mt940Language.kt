package dev.mt940viewer.lang

import com.intellij.lang.Language
import com.intellij.openapi.fileTypes.LanguageFileType
import com.intellij.openapi.util.IconLoader
import javax.swing.Icon

object Mt940Language : Language("MT940") {
    @Suppress("UnusedPrivateMember") // keeps the singleton on deserialization
    private fun readResolve(): Any = Mt940Language
    override fun getDisplayName(): String = "MT940"
}

object Mt940Icons {
    @JvmField
    val FILE: Icon = IconLoader.getIcon("/icons/mt940.svg", Mt940Icons::class.java)
}

class Mt940FileType private constructor() : LanguageFileType(Mt940Language) {
    override fun getName(): String = "MT940"
    override fun getDescription(): String = "SWIFT MT940 Kontoauszug"
    override fun getDefaultExtension(): String = "sta"
    override fun getIcon(): Icon = Mt940Icons.FILE

    companion object {
        @JvmField
        val INSTANCE = Mt940FileType()
    }
}
