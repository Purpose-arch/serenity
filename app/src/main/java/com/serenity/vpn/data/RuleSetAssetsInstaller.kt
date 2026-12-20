package com.serenity.vpn.data

import android.content.Context
import android.util.Log
import com.serenity.vpn.core.rules.RuleSetValidator
import java.io.File

/**
 * Copies bundled fallback `.srs` rule sets from `assets/rules/` into `filesDir/rules/`
 * when a rule file is missing or invalid, so `RULE` mode works immediately offline.
 */
object RuleSetAssetsInstaller {
    private const val LOG_TAG = "RuleSetAssets"
    private const val ASSETS_DIR = "rules"

    fun installIfMissing(context: Context): Int {
        val targetDir = RuleSetUpdater.rulesDir(context.filesDir).apply { mkdirs() }
        val assetNames = runCatching {
            context.assets.list(ASSETS_DIR)?.toList().orEmpty()
        }.getOrDefault(emptyList())
        if (assetNames.isEmpty()) return 0

        var installed = 0
        for (name in assetNames) {
            if (!name.endsWith(".srs")) continue
            val target = File(targetDir, name)
            if (RuleSetValidator.isValidSrsFile(target)) continue
            val tmp = File(targetDir, "$name.asset.tmp")
            val ok = runCatching {
                context.assets.open("$ASSETS_DIR/$name").use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out) }
                }
                if (RuleSetValidator.isValidSrsFile(tmp)) {
                    RuleSetValidator.atomicReplace(tmp, target)
                } else {
                    tmp.delete()
                    false
                }
            }.onFailure {
                Log.w(LOG_TAG, "failed to install asset rule $name: ${it.message}")
                runCatching { tmp.delete() }
            }.getOrDefault(false)
            if (ok) installed++
        }
        return installed
    }
}
