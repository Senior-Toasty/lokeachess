package com.lokeachess.core.stockfish

import android.content.Context
import java.io.File

interface StockfishBinaryLocator {
    fun locateExecutable(config: EngineConfiguration = EngineConfiguration()): Result<File>
}

/**
 * Locates `libstockfish.so` packaged in the Android APK's `nativeLibraryDir`.
 * Requires `android.packaging.jniLibs.useLegacyPackaging = true` so AGP extracts
 * the native ELF binary onto disk with execute permissions across Android API 24+.
 */
class AndroidStockfishBinaryLocator(
    private val context: Context,
) : StockfishBinaryLocator {
    override fun locateExecutable(config: EngineConfiguration): Result<File> {
        val nativeLibDir = context.applicationInfo?.nativeLibraryDir
        if (nativeLibDir.isNullOrBlank()) {
            return Result.failure(
                StockfishError.BinaryNotFound("Android applicationInfo.nativeLibraryDir is unavailable"),
            )
        }
        val fileName = libraryFilename(config)
        val executable = File(nativeLibDir, fileName)
        if (!executable.isFile) {
            return Result.failure(
                StockfishError.BinaryNotFound(
                    "Engine binary not found at ${executable.absolutePath}. " +
                        "Ensure the Android Stockfish build scripts packaged $fileName.",
                ),
            )
        }
        if (!executable.canExecute()) {
            return Result.failure(
                StockfishError.BinaryNotFound(
                    "Stockfish binary at ${executable.absolutePath} is not executable",
                ),
            )
        }
        return Result.success(executable)
    }

    companion object {
        const val STOCKFISH_LIBRARY_FILENAME = "libstockfish.so"
        const val FAIRY_STOCKFISH_LIBRARY_FILENAME = "libfairy_stockfish.so"

        fun libraryFilename(config: EngineConfiguration): String =
            if (config.requiresFairyStockfish) {
                FAIRY_STOCKFISH_LIBRARY_FILENAME
            } else {
                STOCKFISH_LIBRARY_FILENAME
            }
    }
}

class ExplicitStockfishBinaryLocator(
    private val binaryFile: File,
) : StockfishBinaryLocator {
    override fun locateExecutable(config: EngineConfiguration): Result<File> {
        if (!binaryFile.isFile || !binaryFile.canExecute()) {
            return Result.failure(
                StockfishError.BinaryNotFound(
                    "Explicit Stockfish binary not executable at ${binaryFile.absolutePath}",
                ),
            )
        }
        return Result.success(binaryFile)
    }
}
