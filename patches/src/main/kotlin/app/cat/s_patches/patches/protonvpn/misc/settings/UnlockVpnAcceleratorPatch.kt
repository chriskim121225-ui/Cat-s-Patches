package app.cat.s_patches.patches.protonvpn.misc.settings

import app.cat.s_patches.patches.protonvpn.misc.restrictions.restrictionGuardFingerprint
import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal val vpnAcceleratorUiItemFingerprint = fingerprint {
    returns("Ljava/lang/Object;")
    parameters("Ljava/lang/Object;")
    custom { method, _ ->
        if (method.name != "invokeSuspend") return@custom false
        val titleId = resourceId(ResourceType.STRING, "settings_vpn_accelerator_title").toInt()
        method.implementation?.instructions?.any { inst ->
            (inst as? NarrowLiteralInstruction)?.narrowLiteral == titleId
        } == true
    }
}

@Suppress("unused")
val unlockVpnAcceleratorPatch = patch(
    name = "Unlock VPN Accelerator",
    description = "Unlocks the VPN Accelerator setting and removes free-plan restrictions.",
) {
    compatibleWith(AppCompatibilities.PROTON_VPN, AppCompatibilities.PROTON_VPN_FDROID)

    execute {
        val method = vpnAcceleratorUiItemFingerprint.method
        val instructions = method.implementation?.instructions
            ?: throw PatchException("No implementation found in $method")

        // p59.invokeSuspend 내부의 isFreeUser() 호출 결과를 false(0x0)로 덮어써 UI 잠금 해제
        val isFreeIndices = instructions.withIndex()
            .filter { (_, inst) ->
                val ref = inst.getReference<MethodReference>()
                ref != null && ref.name == "isFreeUser" && ref.returnType == "Z"
            }
            .map { it.index }

        if (isFreeIndices.isEmpty()) {
            throw PatchException("Could not find isFreeUser() check in $method")
        }

        isFreeIndices.asReversed().forEach { index ->
            val moveInsn = method.getInstruction(index + 1)
            if (moveInsn.opcode == Opcode.MOVE_RESULT) {
                val reg = (moveInsn as OneRegisterInstruction).registerA
                method.addInstructions(
                    index + 2,
                    "const/4 v$reg, 0x0",
                )
            }
        }

        // 백엔드 제한 가드(getVpnAccelerator)가 존재하는 경우 함께 해제
        try {
            val guardMethod = restrictionGuardFingerprint("getVpnAccelerator").method
            guardMethod.addInstructions(
                0,
                """
                    const/4 v0, 0x0
                    return v0
                """.trimIndent(),
            )
        } catch (_: Exception) {
            // 인라인된 경우 무시
        }
    }
}