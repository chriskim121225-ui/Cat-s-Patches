package app.cat.s_patches.patches.protonvpn.misc.settings

import app.cat.s_patches.patches.protonvpn.misc.restrictions.keepUserSetting
import app.cat.s_patches.patches.protonvpn.misc.restrictions.restrictionGuardFingerprint
import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal object VpnAcceleratorItemFingerprint : Fingerprint(
    name = "invokeSuspend",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    custom = { method, _ ->
        val titleId = resourceId(ResourceType.STRING, "settings_vpn_accelerator_title").toInt()
        method.implementation?.instructions?.any { inst ->
            (inst as? NarrowLiteralInstruction)?.narrowLiteral == titleId
        } == true
    },
)

internal object VpnAcceleratorToggleUpdateFingerprint : Fingerprint(
    returnType = "Lcom/protonvpn/android/settings/data/LocalUserSettings;",
    parameters = listOf(
        "Lcom/protonvpn/android/settings/data/LocalUserSettings;",
        "Ldefpackage/feb;",
        "Z",
        "Ldefpackage/y09;",
    ),
    custom = { method, classDef ->
        classDef.type == "Ldefpackage/kb0;" && method.name == "a"
    },
)

@Suppress("unused")
val unlockVpnAcceleratorPatch = patch(
    name = "Unlock VPN Accelerator",
    description = "Unlocks the VPN Accelerator setting and removes free-plan restrictions.",
) {
    compatibleWith(AppCompatibilities.PROTON_VPN, AppCompatibilities.PROTON_VPN_FDROID)

    execute {
        // 1. p59.invokeSuspend에서 Lu49.<init>의 잠금 플래그(Z, 2번 슬롯)를 0x0으로 설정
        val titleId = resourceId(ResourceType.STRING, "settings_vpn_accelerator_title").toInt()
        val match = VpnAcceleratorItemFingerprint.match()
        val method = match.method
        val instructions = method.implementation?.instructions
            ?: throw PatchException("No implementation found in $method")

        val titleIndex = instructions.indexOfFirst { inst ->
            (inst as? NarrowLiteralInstruction)?.narrowLiteral == titleId
        }
        if (titleIndex < 0) {
            throw PatchException("Could not find settings_vpn_accelerator_title in $method")
        }

        val initIndex = (titleIndex until minOf(titleIndex + 20, instructions.size)).firstOrNull { idx ->
            val ref = instructions[idx].getReference<MethodReference>()
            ref != null && ref.name == "<init>" &&
                ref.parameterTypes.size >= 3 &&
                ref.parameterTypes[0].toString() == "Ljava/io/Serializable;" &&
                ref.parameterTypes[1].toString() == "Z" &&
                ref.parameterTypes[2].toString() == "I"
        } ?: throw PatchException("Could not find Lu49.<init> after settings_vpn_accelerator_title in $method")

        val initInsn = method.getInstruction(initIndex)
        val args = when (initInsn) {
            is RegisterRangeInstruction -> List(initInsn.registerCount) { initInsn.startRegister + it }
            is FiveRegisterInstruction -> listOf(
                initInsn.registerC,
                initInsn.registerD,
                initInsn.registerE,
                initInsn.registerF,
                initInsn.registerG,
            ).take(initInsn.registerCount)
            else -> throw PatchException("Unexpected opcode for <init>: ${initInsn.opcode}")
        }

        val lockFlagRegister = args[2]
        method.addInstruction(initIndex, "const/16 v$lockFlagRegister, 0x0")

        // 2. kb0.a(LocalUserSettings, feb, boolean, y09) 내부의 feb.d() (maxTier >= 2 체크) 결과를 true(0x1)로 강제
        val updateMethod = VpnAcceleratorToggleUpdateFingerprint.method
        val updateInsns = updateMethod.implementation?.instructions
            ?: throw PatchException("No implementation found in $updateMethod")

        val febDIndices = updateInsns.withIndex()
            .filter { (_, inst) ->
                val ref = inst.getReference<MethodReference>()
                ref != null && ref.definingClass == "Ldefpackage/feb;" &&
                    ref.name == "d" && ref.returnType == "Z"
            }
            .map { it.index }

        if (febDIndices.isEmpty()) {
            throw PatchException("Could not find feb.d() check in $updateMethod")
        }

        febDIndices.asReversed().forEach { idx ->
            val moveInsn = updateMethod.getInstruction(idx + 1)
            if (moveInsn.opcode == Opcode.MOVE_RESULT) {
                val reg = (moveInsn as OneRegisterInstruction).registerA
                updateMethod.addInstructions(idx + 2, "const/16 v$reg, 0x1")
            }
        }

        // 3. 무료 유저 설정 초기화 방지
        keepUserSetting(restrictionGuardFingerprint("getVpnAccelerator"))
    }
}