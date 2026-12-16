package app.cat.s_patches.patches.protonvpn.misc.settings

import app.cat.s_patches.patches.protonvpn.misc.restrictions.freeUserCheckFingerprint
import app.cat.s_patches.patches.protonvpn.misc.restrictions.restrictionGuardFingerprint
import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val LOCAL_USER_SETTINGS = "Lcom/protonvpn/android/settings/data/LocalUserSettings;"
private const val VPN_ACCELERATOR_PROPERTY = "VpnAccelerator"

@Suppress("unused")
val unlockVpnAcceleratorPatch = patch(
    name = "Unlock VPN Accelerator",
    description = "Unlocks the VPN Accelerator setting and removes free-plan restrictions.",
) {
    compatibleWith(AppCompatibilities.PROTON_VPN, AppCompatibilities.PROTON_VPN_FDROID)

    execute {
        // 1. LocalUserSettings의 VpnAccelerator getter를 읽는 무료 사용자 체크 분기 해제
        val getters = classDefBy(LOCAL_USER_SETTINGS).methods.filter {
            VPN_ACCELERATOR_PROPERTY in it.name && it.parameterTypes.isEmpty() && it.returnType != "V"
        }

        if (getters.isNotEmpty()) {
            val readFilters = getters.map { methodCall(it, location = MatchAfterWithin(10)) }.toTypedArray()
            try {
                val checkMatch = freeUserCheckFingerprint(followingFilters = readFilters).match()
                val method = checkMatch.method
                val instructions = method.implementation?.instructions.orEmpty()
                instructions.withIndex()
                    .filter { (_, inst) ->
                        val ref = inst.getReference<MethodReference>()
                        ref != null && ref.name == "isFreeUser" && ref.returnType == "Z"
                    }
                    .map { it.index }
                    .asReversed()
                    .forEach { index ->
                        val moveInsn = method.getInstruction(index + 1)
                        if (moveInsn.opcode == Opcode.MOVE_RESULT) {
                            val reg = (moveInsn as OneRegisterInstruction).registerA
                            method.addInstructions(index + 2, "const/4 v$reg, 0x0")
                        }
                    }
            } catch (_: Exception) {
                // 인라인된 경우 다음 단계에서 처리
            }
        }

        // 2. getVpnAccelerator 제한 가드 메서드가 존재하는 경우 함께 해제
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