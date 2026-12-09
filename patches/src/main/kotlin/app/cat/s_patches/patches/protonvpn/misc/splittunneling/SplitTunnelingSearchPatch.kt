package app.cat.s_patches.patches.protonvpn.misc.splittunneling

import app.cat.s_patches.patches.shared.compat.AppCompatibilities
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

@Suppress("unused")
val splitTunnelingSearchPatch = patch(
    name = "Split tunneling search",
    description = "Adds a search bar overlay to filter apps by name or package in split tunneling settings.",
) {
    compatibleWith(AppCompatibilities.PROTON_VPN, AppCompatibilities.PROTON_VPN_FDROID)
    extendWith("extensions/extension.mpe")

    execute {
        val activityMethod = splitTunnelingActivityOnCreateFingerprint.method
        val actInsns = activityMethod.implementation!!.instructions
        val actReturnIdx = actInsns.indexOfLast { it.opcode == Opcode.RETURN_VOID }
        if (actReturnIdx > 0) {
            activityMethod.addInstructions(
                actReturnIdx,
                """
                    invoke-static/range { p0 .. p0 }, $ATTACH_OVERLAY
                """.trimIndent(),
            )
        }

        val mapperMethod = splitTunnelingUiRowMapperFingerprint.method
        val mapperInsns = mapperMethod.implementation!!.instructions
        val returnIndices = mapperInsns.mapIndexedNotNull { index, inst ->
            if (inst.opcode == Opcode.RETURN_OBJECT) index else null
        }.asReversed()

        for (retIdx in returnIndices) {
            val retReg = (mapperInsns[retIdx] as OneRegisterInstruction).registerA
            mapperMethod.addInstructions(
                retIdx,
                """
                    invoke-static/range { v$retReg .. v$retReg }, $FILTER_ROWS
                    move-result-object v$retReg
                """.trimIndent(),
            )
        }
    }
}