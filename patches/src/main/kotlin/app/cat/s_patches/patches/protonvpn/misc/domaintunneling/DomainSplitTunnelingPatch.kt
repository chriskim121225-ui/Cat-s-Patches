package app.cat.s_patches.patches.protonvpn.misc.domaintunneling

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.cat.s_patches.patches.protonvpn.misc.anchors.resourceFieldsPatch
import app.cat.s_patches.patches.protonvpn.misc.splittunneling.IncludedAppsRowFingerprint
import app.cat.s_patches.patches.shared.compat.AppCompatibilities
import app.cat.s_patches.patches.shared.misc.extension.protonSplitTunnelingRulesExtensionPatch
import app.cat.s_patches.patches.shared.misc.proton.SettingsRowIcon
import app.cat.s_patches.patches.shared.misc.proton.SettingsRowSpec
import app.cat.s_patches.patches.shared.misc.proton.SettingsRowSummary
import app.cat.s_patches.patches.shared.misc.proton.addSettingsRowMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.util.logging.Logger

private const val HOOK_CLASS = "Lapp/hxreborn/extension/protonvpn/DomainTunnelHook;"
private const val MERGE_INCLUDED = "$HOOK_CLASS->mergeIncludedIps(Ljava/util/List;)Ljava/util/List;"
private const val MERGE_EXCLUDED = "$HOOK_CLASS->mergeExcludedIps(Ljava/util/List;)Ljava/util/List;"

private const val DOMAINS_ROW_TITLE = "Domains"
private const val DOMAINS_ROW_CLICK = "$HOOK_CLASS->domainsRowOnClick(Ljava/lang/Class;)Ljava/lang/Object;"
private const val DOMAINS_ROW_SUMMARY = "$HOOK_CLASS->domainsRowSummary()Ljava/lang/String;"
private const val DOMAINS_ROW_METHOD = "domainSplitTunnelingRow"
private const val ICON_PARAMETER = 1
private const val TITLE_PARAMETER = 2
private const val SUMMARY_PARAMETER = 3
private const val ON_CLICK_PARAMETER = 8
private const val COMPOSER_PARAMETER = 9

private val logger = Logger.getLogger("app.cat.s_patches.patches.protonvpn.misc.domaintunneling")

private fun MutableMethod.injectIpMerge(getterName: String, helperSignature: String) {
    val instructions = implementation?.instructions
        ?: throw PatchException("No implementation found in $this")

    val readIndices = instructions.withIndex()
        .filter { (_, insn) ->
            val ref = insn.getReference<MethodReference>()
            ref != null && ref.name == getterName && ref.returnType == "Ljava/util/List;"
        }
        .map { it.index }

    if (readIndices.isEmpty()) {
        throw PatchException("Could not find call to $getterName() in $this")
    }

    readIndices.asReversed().forEach { index ->
        val moveInsn = getInstruction(index + 1)
        if (moveInsn.opcode != Opcode.MOVE_RESULT_OBJECT) {
            throw PatchException("Expected move-result-object after $getterName() at $index in $this")
        }
        val listRegister = (moveInsn as OneRegisterInstruction).registerA
        addInstructions(
            index + 2,
            """
                invoke-static/range { v$listRegister .. v$listRegister }, $helperSignature
                move-result-object v$listRegister
            """,
        )
    }
}

private fun addDomainsRow() {
    val match = IncludedAppsRowFingerprint.match()
    val (_, _, rowCall) = match.instructionMatches
    val rowMethod = match.classDef.addSettingsRowMethod(
        match.method,
        rowCall.index,
        TITLE_PARAMETER,
        ON_CLICK_PARAMETER,
        SettingsRowIcon(ICON_PARAMETER, resourceId(ResourceType.DRAWABLE, "ic_proton_sliders")),
        COMPOSER_PARAMETER,
        SettingsRowSpec(
            title = DOMAINS_ROW_TITLE,
            onClickCall = DOMAINS_ROW_CLICK,
            methodName = DOMAINS_ROW_METHOD,
            summary = SettingsRowSummary(SUMMARY_PARAMETER, DOMAINS_ROW_SUMMARY),
            defaultModifier = true,
        ),
    )

    // 생성된 domainSplitTunnelingRow 메서드 내부의 boolean 파라미터(v5, v6, v7) 중
    // 비활성화된 enabled 플래그(v5)를 true(0x1)로 활성화하여 클릭 이벤트 수신 보장
    val generatedMethod = match.classDef.methods.first { it.name == DOMAINS_ROW_METHOD }
    val insns = generatedMethod.implementation!!.instructions
    val constZeroIndices = insns.withIndex()
        .filter { (_, insn) ->
            insn.opcode == Opcode.CONST &&
                (insn as OneRegisterInstruction).registerA in listOf(5, 6, 7)
        }
        .map { it.index }

    if (constZeroIndices.isNotEmpty()) {
        // v5(enabled 플래그)를 0x1(true)로 설정
        generatedMethod.addInstructions(
            constZeroIndices.first() + 1,
            "const/4 v5, 0x1",
        )
    }

    val row = match.method.getInstruction<RegisterRangeInstruction>(rowCall.index)
    val composer = row.startRegister + COMPOSER_PARAMETER
    match.method.addInstructions(
        rowCall.index + 1,
        "invoke-static/range { v$composer .. v$composer }, $rowMethod",
    )
}

@Suppress("unused")
val domainSplitTunnelingPatch: Patch = patch(
    name = "Domain split tunneling",
    description = "Adds domain-based split tunneling with Cloudflare DoH (1.1.1.1) resolution and UI management.",
) {
    compatibleWith(AppCompatibilities.PROTON_VPN, AppCompatibilities.PROTON_VPN_FDROID)
    dependsOn(
        resourceFieldsPatch,
        protonSplitTunnelingRulesExtensionPatch,
    )

    execute {
        val match = ipRoutesBuilderFingerprint.match()
        match.method.apply {
            injectIpMerge("getIncludedIps", MERGE_INCLUDED)
            injectIpMerge("getExcludedIps", MERGE_EXCLUDED)
        }

        try {
            addDomainsRow()
        } catch (ex: PatchException) {
            logger.warning("Skipped Domains row on split tunneling screen: ${ex.message}")
        }
    }
}