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
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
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
        // 1. Lp59;->invokeSuspend 내에서 settings_vpn_accelerator_title 직후의 항목 생성자 잠금 플래그(Z)를 0x0으로 설정
        val titleId = resourceId(ResourceType.STRING, "settings_vpn_accelerator_title").toInt()
        val method = vpnAcceleratorUiItemFingerprint.method
        val instructions = method.implementation?.instructions
            ?: throw PatchException("No implementation found in $method")

        val titleIndex = instructions.indexOfFirst { inst ->
            (inst as? NarrowLiteralInstruction)?.narrowLiteral == titleId
        }
        if (titleIndex < 0) {
            throw PatchException("Could not find settings_vpn_accelerator_title in $method")
        }

        val initIndex = (titleIndex until minOf(titleIndex + 25, instructions.size)).firstOrNull { idx ->
            val ref = instructions[idx].getReference<MethodReference>()
            ref != null && ref.name == "<init>" && ref.parameterTypes.size >= 5 &&
                ref.parameterTypes[0].toString() == "Ljava/io/Serializable;" &&
                ref.parameterTypes[1].toString() == "Z"
        } ?: throw PatchException("Could not find setting item constructor after titleId in $method")

        val initInsn = method.getInstruction(initIndex)
        val boolRegister = when (initInsn.opcode) {
            Opcode.INVOKE_DIRECT_RANGE -> (initInsn as RegisterRangeInstruction).startRegister + 2
            Opcode.INVOKE_DIRECT -> (initInsn as FiveRegisterInstruction).registerE
            else -> throw PatchException("Unexpected opcode for <init>: ${initInsn.opcode}")
        }

        method.addInstructions(
            initIndex,
            "const/4 v$boolRegister, 0x0",
        )

        // 2. 백엔드 제한 가드(getVpnAccelerator)가 존재하는 경우 함께 해제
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