package app.cat.s_patches.patches.protonvpn.misc.settings

import app.cat.s_patches.patches.protonvpn.misc.anchors.resourceField
import app.cat.s_patches.patches.protonvpn.misc.restrictions.keepUserSetting
import app.cat.s_patches.patches.protonvpn.misc.restrictions.restrictionGuardFingerprint
import app.cat.s_patches.patches.protonvpn.misc.restrictions.unlockUserSetting
import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType

internal object VpnAcceleratorViewStateFingerprint : Fingerprint(
    name = "<init>",
    filters = listOf(resourceField(ResourceType.STRING, "settings_vpn_accelerator_title")),
)

@Suppress("unused")
val unlockVpnAcceleratorPatch = patch(
    name = "Unlock VPN Accelerator",
    description = "Unlocks the VPN Accelerator setting and removes free-plan restrictions.",
) {
    compatibleWith(AppCompatibilities.PROTON_VPN, AppCompatibilities.PROTON_VPN_FDROID)

    execute {
        val restriction = restrictionGuardFingerprint("getVpnAccelerator")
        try {
            unlockUserSetting(VpnAcceleratorViewStateFingerprint, restriction)
        } catch (_: Exception) {
            // ViewState 구조가 다를 경우 최소한 설정 강제 초기화만 방지
            keepUserSetting(restriction)
        }
    }
}