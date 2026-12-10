package app.cat.s_patches.patches.protonvpn.misc.splittunneling

import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fingerprint
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation

private const val HOOK_CLASS = "Lapp/template/extension/extension/SplitTunnelingSearchHook;"
private const val ATTACH_OVERLAY = "$HOOK_CLASS->attachSearchOverlay(Landroid/app/Activity;)V"
private const val ON_RENDER_STATE = "$HOOK_CLASS->onRenderSplitTunnelState(Ljava/lang/Object;Ljava/lang/Object;)V"

internal val splitTunnelingActivityOnCreateFingerprint = fingerprint {
    returns("V")
    parameters("Landroid/os/Bundle;")
    custom { method, classDef ->
        classDef.type.endsWith("/SettingsSplitTunnelAppsActivity;") && method.name == "onCreate"
    }
}

internal val splitTunnelingRenderComposableFingerprint = fingerprint {
    returns("V")
    parameters("Lii9;", "Lth9;", "Lsc5;", "Lkn3;", "Lkn3;", "Lzm3;", "Ld26;", "Lcf1;", "I")
    custom { method, classDef ->
        classDef.type == "Lot4;" && method.name == "p"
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
        if (activityMethod.implementation?.instructions?.isNotEmpty() == true) {
            activityMethod.addInstruction(
                0,
                "invoke-static {p0}, $ATTACH_OVERLAY",
            )
        }

        val renderMethod = splitTunnelingRenderComposableFingerprint.method
        val oldImpl = renderMethod.implementation
        if (oldImpl != null && oldImpl.instructions.isNotEmpty()) {
            // 파라미터 9개(9레지스터)를 제외한 기존 로컬 레지스터 수 계산 후 +2 확보
            val paramRegs = 9
            val oldLocalCount = oldImpl.registerCount - paramRegs
            val newImpl = MutableMethodImplementation(oldImpl)
            val clonedImpl = MutableMethodImplementation(oldImpl.registerCount + 2)
            for (inst in newImpl.instructions) {
                clonedImpl.addInstruction(inst)
            }
            for (tryBlock in newImpl.tryBlocks) {
                clonedImpl.addCatch(
                    tryBlock.exceptionType,
                    tryBlock.startCodeAddress,
                    tryBlock.endCodeAddress,
                    tryBlock.handlerCodeAddress,
                )
            }
            renderMethod.implementation = clonedImpl

            val tmpReg1 = "v$oldLocalCount"
            val tmpReg2 = "v${oldLocalCount + 1}"

            renderMethod.addInstructions(
                0,
                """
                    move-object/from16 $tmpReg1, p1
                    move-object/from16 $tmpReg2, p7
                    invoke-static {$tmpReg1, $tmpReg2}, $ON_RENDER_STATE
                """.trimIndent(),
            )
        }
    }
}