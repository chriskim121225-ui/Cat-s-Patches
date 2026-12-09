package app.cat.s_patches.patches.protonvpn.misc.upselling

import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fingerprint
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction

internal val upgradeDialogOnCreateFingerprint = fingerprint {
    returns("V")
    parameters("Landroid/os/Bundle;")
    custom { method, classDef ->
        classDef.type == "Lcom/protonvpn/android/ui/planupgrade/comparison_table/UpgradeDialogActivity;" &&
            method.name == "onCreate"
    }
}

private const val TARGET_STRING_ID = 0x7f1302c3

private fun hasTargetResourceId(method: com.android.tools.smali.dexlib2.iface.Method): Boolean {
    return method.implementation?.instructions?.any { inst ->
        when (inst.opcode) {
            Opcode.CONST, Opcode.CONST_16, Opcode.CONST_4, Opcode.CONST_HIGH16 -> {
                (inst as? NarrowLiteralInstruction)?.narrowLiteral == TARGET_STRING_ID ||
                    inst.toString().contains("0x7f1302c3", ignoreCase = true)
            }
            else -> false
        }
    } == true
}

internal val homeUpsellCarouselHeadlineFingerprint = fingerprint {
    returns("Ljava/lang/Object;")
    custom { method, _ ->
        hasTargetResourceId(method)
    }
}

@Suppress("unused")
val hideUpgradePromotionsCompatPatch = patch(
    name = "Hide upgrade promotions (5.22.38+)",
    description = "Hides upgrade comparison dialogs and home upsell carousel banners on Proton VPN 5.22.38.0+.",
) {
    compatibleWith(AppCompatibilities.PROTON_VPN, AppCompatibilities.PROTON_VPN_FDROID)

    execute {
        // 1. UpgradeDialogActivity 진입 즉시 종료
        upgradeDialogOnCreateFingerprint.method.addInstructions(
            0,
            """
                invoke-virtual {p0}, Landroid/app/Activity;->finish()V
                return-void
            """.trimIndent(),
        )

        // 2. 홈 업셀 캐러셀 헤드라인이 빈 목록(업셀 상태)일 때 렌더링 생략
        val carouselMethod = homeUpsellCarouselHeadlineFingerprint.method
        val instructions = carouselMethod.implementation!!.instructions
        val constIndex = instructions.indexOfFirst { inst ->
            when (inst.opcode) {
                Opcode.CONST, Opcode.CONST_16, Opcode.CONST_4, Opcode.CONST_HIGH16 -> {
                    (inst as? NarrowLiteralInstruction)?.narrowLiteral == TARGET_STRING_ID ||
                        inst.toString().contains("0x7f1302c3", ignoreCase = true)
                }
                else -> false
            }
        }
        if (constIndex > 0) {
            carouselMethod.addInstructions(
                constIndex,
                """
                    const/4 v0, 0x0
                    return-object v0
                """.trimIndent(),
            )
        }
    }
}