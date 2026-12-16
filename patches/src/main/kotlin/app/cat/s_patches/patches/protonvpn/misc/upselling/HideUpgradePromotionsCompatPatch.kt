package app.cat.s_patches.patches.protonvpn.misc.upselling

import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fingerprint
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction

internal val upgradeDialogOnCreateFingerprint = fingerprint {
    returns("V")
    parameters("Landroid/os/Bundle;")
    custom { method, classDef ->
        classDef.type == "Lcom/protonvpn/android/ui/planupgrade/comparison_table/UpgradeDialogActivity;" &&
            method.name == "onCreate"
    }
}

internal val homeUpsellCarouselHeadlineFingerprint = fingerprint {
    returns("Ljava/lang/Object;")
    custom { method, _ ->
        val headlineId = resourceId(ResourceType.STRING, "home_upsell_carousel_headline").toInt()
        method.implementation?.instructions?.any { inst ->
            (inst as? NarrowLiteralInstruction)?.narrowLiteral == headlineId
        } == true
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

        // 2. 홈 업셀 캐러셀 렌더링 진입 즉시 Unit 반환하여 배너 숨김
        homeUpsellCarouselHeadlineFingerprint.method.addInstructions(
            0,
            """
                sget-object v0, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
                return-object v0
            """.trimIndent(),
        )
    }
}