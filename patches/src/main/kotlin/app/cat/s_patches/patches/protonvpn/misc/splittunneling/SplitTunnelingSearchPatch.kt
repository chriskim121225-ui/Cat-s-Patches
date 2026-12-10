package app.cat.s_patches.patches.protonvpn.misc.splittunneling

import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fingerprint
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val HOOK_CLASS = "Lapp/template/extension/extension/SplitTunnelingSearchHook;"
private const val FILTER_ROWS = "$HOOK_CLASS->filterUiRows(Ljava/lang/Object;)Ljava/lang/Object;"
private const val ATTACH_OVERLAY = "$HOOK_CLASS->attachSearchOverlay(Landroid/app/Activity;)V"

internal val splitTunnelingActivityOnCreateFingerprint = fingerprint {
    returns("V")
    parameters("Landroid/os/Bundle;")
    custom { method, classDef ->
        classDef.type.endsWith("/SettingsSplitTunnelAppsActivity;") && method.name == "onCreate"
    }
}

internal val splitTunnelingUiRowMapperFingerprint = fingerprint {
    parameters("Ljava/util/List;", "L")
    strings("call to 'resume' before 'invoke' with coroutine")
    custom { method, classDef ->
        classDef.type == "Lci9;" && method.name == "b"
    }
}

internal val splitTunnelingStateBuilderFingerprint = fingerprint {
    parameters("Ljava/lang/Object;")
    custom { method, classDef ->
        classDef.type == "Lbi9;" && method.name == "invokeSuspend"
    }
}

@Suppress("unused")
val splitTunnelingSearchPatch = patch(
    name = "Split tunneling search",
    description = "Adds a search bar overlay to filter apps by name or package in split tunneling settings.",
) {
    compatibleWith(AppCompatibilities.PROTON_VPN, AppCompatibilities.PROTON_VPN_FDROID)
    extendWith("extensions/extension.mpe")

    execute {
        val activityMethod = splitTunnelingActivityOnCreateFingerprint.method
        val actImpl = activityMethod.implementation!!
        if (actImpl.instructions.isNotEmpty()) {
            activityMethod.addInstruction(
                0,
                "invoke-static {p0}, $ATTACH_OVERLAY",
            )
        }

        val mapperMethod = splitTunnelingUiRowMapperFingerprint.method
        val mapperImpl = mapperMethod.implementation!!
        val mapperLocalCount = mapperImpl.registerCount - mapperMethod.parameters.size
        val mapperReturnIndices = mapperImpl.instructions.mapIndexedNotNull { index, inst ->
            if (inst.opcode == Opcode.RETURN_OBJECT) index else null
        }.asReversed()

        for (retIdx in mapperReturnIndices) {
            val rawReg = (mapperImpl.instructions[retIdx] as OneRegisterInstruction).registerA
            val regExpr = if (rawReg < mapperLocalCount) "v$rawReg" else "p${rawReg - mapperLocalCount}"
            mapperMethod.addInstructions(
                retIdx,
                """
                    invoke-static {$regExpr}, $FILTER_ROWS
                    move-result-object $regExpr
                """.trimIndent(),
            )
        }

        runCatching {
            val builderMethod = splitTunnelingStateBuilderFingerprint.method
            val builderImpl = builderMethod.implementation!!
            val builderLocalCount = builderImpl.registerCount - builderMethod.parameters.size
            val builderReturnIndices = builderImpl.instructions.mapIndexedNotNull { index, inst ->
                if (inst.opcode == Opcode.RETURN_OBJECT) index else null
            }.asReversed()

            for (retIdx in builderReturnIndices) {
                val rawReg = (builderImpl.instructions[retIdx] as OneRegisterInstruction).registerA
                val regExpr = if (rawReg < builderLocalCount) "v$rawReg" else "p${rawReg - builderLocalCount}"
                builderMethod.addInstructions(
                    retIdx,
                    """
                        invoke-static {$regExpr}, $FILTER_ROWS
                        move-result-object $regExpr
                    """.trimIndent(),
                )
            }
        }
    }
}