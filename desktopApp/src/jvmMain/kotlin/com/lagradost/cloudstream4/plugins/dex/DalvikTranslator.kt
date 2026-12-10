package com.lagradost.cloudstream4.plugins.dex

import com.googlecode.d2j.Method
import com.googlecode.d2j.dex.ClassVisitorFactory
import com.googlecode.d2j.dex.DexExceptionHandler
import com.googlecode.d2j.dex.ExDex2Asm
import com.googlecode.d2j.node.DexFileNode
import com.googlecode.d2j.node.DexMethodNode
import com.googlecode.d2j.reader.DexFileReader
import com.googlecode.d2j.reader.MultiDexFileReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** What one translation produced: how many classes came out and which methods could not. */
internal data class DalvikTranslation(
    val classes: Int,
    val failedMethods: List<String>,
)

/**
 * Turns the Dalvik bytecode inside a phone extension into ordinary JVM classes.
 *
 * The extension file is an archive holding `manifest.json` and `classes.dex`. The dex
 * is read with the dex2jar reader (Apache-2.0), every class is emitted through ASM, and
 * the result is written as a jar next to the original. Nothing Android specific is
 * invented here: the classes that the code asks for are provided by the stubs in the
 * `android` package of this module.
 *
 * A method that cannot be translated is not fatal. Its body becomes a throw with the
 * method name in the message, so one broken feature does not hide the rest of the
 * extension and the reason is visible when it is used.
 */
internal object DalvikTranslator {
    fun translate(archive: File, target: File): DalvikTranslation {
        val bytes = archive.readBytes()
        val reader = MultiDexFileReader.open(bytes)
        val fileNode = DexFileNode()
        reader.accept(
            fileNode,
            DexFileReader.SKIP_DEBUG or
                DexFileReader.IGNORE_READ_EXCEPTION or
                DexFileReader.DONT_SANITIZE_NAMES
        )

        val emitted = LinkedHashMap<String, ByteArray>()
        val failed = mutableListOf<String>()

        val handler = object : DexExceptionHandler {
            override fun handleFileException(e: Exception) {
                failed += "file: ${e.message}"
            }

            override fun handleMethodTranslateException(
                method: Method,
                methodNode: DexMethodNode,
                visitor: MethodVisitor,
                e: Exception,
            ) {
                failed += "${method.owner}->${method.name}${method.desc}"
                val message = "This method could not be translated: ${method.owner}->${method.name}"
                visitor.visitTypeInsn(Opcodes.NEW, "java/lang/RuntimeException")
                visitor.visitInsn(Opcodes.DUP)
                visitor.visitLdcInsn(message)
                visitor.visitMethodInsn(
                    Opcodes.INVOKESPECIAL,
                    "java/lang/RuntimeException",
                    "<init>",
                    "(Ljava/lang/String;)V",
                    false
                )
                visitor.visitInsn(Opcodes.ATHROW)
            }
        }

        val factory = ClassVisitorFactory { name ->
            val writer = ClassWriter(ClassWriter.COMPUTE_MAXS)
            object : ClassVisitor(Opcodes.ASM9, writer) {
                override fun visitEnd() {
                    super.visitEnd()
                    emitted[name] = writer.toByteArray()
                }
            }
        }

        ExDex2Asm(handler).convertDex(fileNode, factory)

        if (emitted.isEmpty()) {
            val reason = failed.firstOrNull() ?: "the archive holds no classes"
            throw IllegalStateException("The Android build could not be converted: $reason")
        }

        write(target, emitted)
        return DalvikTranslation(emitted.size, failed)
    }

    private fun write(target: File, classes: Map<String, ByteArray>) {
        target.parentFile?.mkdirs()
        val part = File(target.parentFile, "${target.name}.part")
        ZipOutputStream(part.outputStream().buffered()).use { zip ->
            classes.forEach { (name, code) ->
                zip.putNextEntry(ZipEntry("$name.class"))
                zip.write(code)
                zip.closeEntry()
            }
        }
        if (target.exists() && !target.delete()) throw IllegalStateException("Cannot replace ${target.name}")
        if (!part.renameTo(target)) throw IllegalStateException("Cannot write ${target.name}")
    }
}
