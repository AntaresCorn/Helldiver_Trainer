package cn.antares.helldiver_trainer.buildlogic

import kotlinx.serialization.json.Json
import org.gradle.api.GradleException
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiPhase4WeaponValidatorAndGeneratorTest {

    private val json = Json { ignoreUnknownKeys = false }

    private fun createValidVp8lWebp(width: Int, height: Int, paddingBytes: Int = 0): ByteArray {
        val totalSize = maxOf(32, 25 + paddingBytes)
        val out = ByteArray(totalSize)
        "RIFF".toByteArray(Charsets.US_ASCII).copyInto(out, 0)
        val riffSize = totalSize - 8
        out[4] = (riffSize and 0xFF).toByte()
        out[5] = ((riffSize ushr 8) and 0xFF).toByte()
        out[6] = ((riffSize ushr 16) and 0xFF).toByte()
        out[7] = ((riffSize ushr 24) and 0xFF).toByte()
        "WEBP".toByteArray(Charsets.US_ASCII).copyInto(out, 8)
        "VP8L".toByteArray(Charsets.US_ASCII).copyInto(out, 12)
        val chunkSize = totalSize - 20
        out[16] = (chunkSize and 0xFF).toByte()
        out[17] = ((chunkSize ushr 8) and 0xFF).toByte()
        out[18] = ((chunkSize ushr 16) and 0xFF).toByte()
        out[19] = ((chunkSize ushr 24) and 0xFF).toByte()
        out[20] = 0x2F
        val bits = ((width - 1) and 0x3FFF) or (((height - 1) and 0x3FFF) shl 14)
        out[21] = (bits and 0xFF).toByte()
        out[22] = ((bits ushr 8) and 0xFF).toByte()
        out[23] = ((bits ushr 16) and 0xFF).toByte()
        out[24] = ((bits ushr 24) and 0xFF).toByte()
        return out
    }

    private fun createPhase4Workspace(includeAttachmentsFile: Boolean = true): Pair<File, File> {
        val root = Files.createTempDirectory("wiki-phase4-test").toFile()
        val contentDir = File(root, "wiki-content").apply { mkdirs() }
        val mokoImages = File(root, "images").apply { mkdirs() }

        File(contentDir, "stratagems").mkdirs()
        File(contentDir, "weapons/primary").mkdirs()
        File(contentDir, "weapons/throwable").mkdirs()
        File(contentDir, "enemies/terminid").mkdirs()
        File(contentDir, "rules").mkdirs()
        File(contentDir, "assets/weapons").mkdirs()
        File(contentDir, "assets/weapon_attachments").mkdirs()
        File(contentDir, "assets/portraits").mkdirs()
        File(contentDir, "matchups").mkdirs()

        File(mokoImages, "sw_autocannon.svg").writeText("<svg/>")

        File(contentDir, "sources.json").writeText(
            """
            {
              "sources": [
                {
                  "sourceId": "src_wiki",
                  "title": "Helldivers Wiki",
                  "sourceType": "wiki_gg",
                  "url": "https://helldivers.wiki.gg/",
                  "license": "CC BY-NC-SA 4.0",
                  "attribution": "Helldivers Wiki Contributors"
                },
                {
                  "sourceId": "src_att",
                  "title": "Helldivers Wiki Weapon Attachments",
                  "sourceType": "wiki_gg",
                  "url": "https://helldivers.wiki.gg/wiki/Weapon_Customization",
                  "license": "CC BY-NC-SA 4.0"
                },
                {
                  "sourceId": "src_proc",
                  "title": "Warbond Catalog",
                  "sourceType": "official"
                },
                {
                  "sourceId": "src_tip",
                  "title": "Field Manual",
                  "sourceType": "official"
                },
                {
                  "sourceId": "src_demo",
                  "title": "Demolition Test",
                  "sourceType": "patch_notes"
                }
              ]
            }
            """.trimIndent(),
        )

        File(contentDir, "assets/weapons/wp_r36_eruptor.webp")
            .writeBytes(createValidVp8lWebp(640, 360))
        File(contentDir, "assets/weapons/wp_plas39_accelerator.webp")
            .writeBytes(createValidVp8lWebp(640, 360))
        File(contentDir, "assets/weapon_attachments/att_reflex_sight.webp")
            .writeBytes(createValidVp8lWebp(128, 128))
        File(contentDir, "assets/portraits/charger_portrait.webp")
            .writeBytes(createValidVp8lWebp(400, 400))

        if (includeAttachmentsFile) {
            File(contentDir, "rules/weapon_attachments.json").writeText(
                """
                {
                  "slots": [
                    { "slotId": "optics", "labelZh": "瞄准镜", "order": 1 },
                    { "slotId": "muzzle", "labelZh": "枪口 / 透镜", "order": 2 },
                    { "slotId": "underbarrel", "labelZh": "下挂配件", "order": 3 },
                    { "slotId": "magazine", "labelZh": "弹匣 / 散热器", "order": 4 }
                  ],
                  "attachments": [
                    {
                      "attachmentId": "att_reflex_sight",
                      "slot": "optics",
                      "nameZh": "反射瞄准镜",
                      "nameEn": "Reflex Sight",
                      "descriptionZh": "适合近中距离快速瞄准的红点瞄具。",
                      "imageAssetKey": "att_reflex_sight",
                      "sourceId": "src_att",
                      "variants": [
                        {
                          "variantId": "default",
                          "labelZh": null,
                          "ergonomicsDelta": "-1",
                          "opticRangeMeters": "25m / 50m / 100m"
                        },
                        {
                          "variantId": "alt_compact",
                          "labelZh": "紧凑型",
                          "ergonomicsDelta": "0"
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent(),
            )
        }

        File(contentDir, "enemies/terminid/heavy.json").writeText(
            """
            {
              "entries": [
                {
                  "entryId": "hd2.enemy.charger",
                  "kind": "enemy",
                  "nameZh": "强袭虫",
                  "portraitAssetKey": "charger_portrait",
                  "sourceId": "src_wiki",
                  "enemy": {
                    "faction": "terminid",
                    "sizeClass": "heavy",
                    "familyKey": "charger",
                    "parts": [
                      { "partId": "head", "nameZh": "头部", "armor": { "status": "known", "value": 4 } }
                    ]
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        File(contentDir, "stratagems/support_weapon.json").writeText(
            """
            {
              "entries": [
                {
                  "entryId": "hd2.stratagem.autocannon",
                  "kind": "stratagem",
                  "nameZh": "机炮",
                  "iconKey": "sw_autocannon",
                  "sourceId": "src_wiki",
                  "stratagem": {
                    "category": "support_weapon",
                    "directions": ["DOWN", "LEFT", "DOWN", "UP", "UP", "RIGHT"],
                    "training": { "legacyId": "sw_1", "order": 1 },
                    "weaponProfile": {
                      "configurations": [
                        {
                          "configId": "aphet",
                          "labelZh": "穿甲高爆",
                          "modelCode": "AC-8",
                          "attacks": [
                            {
                              "attackId": "aphet_round",
                              "nameZh": "20mm 穿甲高爆弹",
                              "armorPenetration": { "status": "known", "value": 4 },
                              "components": [
                                {
                                  "componentId": "direct",
                                  "labelZh": "直击",
                                  "componentKind": "direct",
                                  "armorPenetration": { "status": "known", "value": 4 }
                                }
                              ]
                            }
                          ]
                        }
                      ]
                    }
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        File(contentDir, "weapons/primary/sniper_rifle.json").writeText(
            """
            {
              "entries": [
                {
                  "entryId": "hd2.weapon.plas39_accelerator",
                  "kind": "weapon",
                  "nameZh": "PLAS-39 加速步枪",
                  "nameEn": "PLAS-39 Accelerator Rifle",
                  "portraitAssetKey": "wp_plas39_accelerator",
                  "sourceId": "src_wiki",
                  "weapon": {
                    "slot": "primary",
                    "weaponClass": "sniper_rifle",
                    "weaponTraits": ["重型穿甲", "连发脉冲"],
                    "procurement": {
                      "sourceZh": "联动赠送",
                      "currencyType": "free",
                      "costAmount": 0,
                      "sourceId": "src_proc"
                    },
                    "functionalityParagraphs": ["发射高初速三连发等离子脉冲弹。"],
                    "tacticalTips": [
                      {
                        "textZh": "适合远距离精确点杀重甲弱点。",
                        "subTips": ["可有效打击强袭虫头部"],
                        "relatedEntryIds": ["hd2.enemy.charger"],
                        "sourceId": "src_tip"
                      }
                    ],
                    "knownIssues": ["远距离衰减较明显。"],
                    "attachments": [
                      {
                        "slot": "optics",
                        "attachmentId": "att_reflex_sight",
                        "variantId": "default",
                        "unlockLevel": 1,
                        "costRequisition": 0,
                        "isBuiltIn": false,
                        "isDefault": true
                      }
                    ],
                    "configurations": [
                      {
                        "configId": "burst",
                        "labelZh": "三连发模式",
                        "modelCode": "PLAS-39",
                        "roundType": "mags",
                        "chamberCapacity": 0,
                        "magazineCapacity": { "status": "known", "value": 9 },
                        "startingReserve": { "status": "known", "value": 6 },
                        "maxReserve": { "status": "known", "value": 8 },
                        "supplyBoxRefill": { "status": "known", "value": 4 },
                        "ammoBoxRefill": { "status": "known", "value": 2 },
                        "fireRateRpm": { "status": "known", "value": 600 },
                        "reloadTimeSeconds": { "status": "known", "value": 2.8 },
                        "tacticalReloadTimeSeconds": { "status": "known", "value": 2.0 },
                        "ergonomics": { "status": "known", "value": 40 },
                        "sway": { "status": "known", "value": 1.1 },
                        "recoilPanel": { "status": "known", "value": 18 },
                        "recoilProfile": {
                          "driftX": 2.0,
                          "driftY": 4.0,
                          "climbX": 1.0,
                          "climbY": 8.0,
                          "spreadX": 0.5,
                          "spreadY": 0.5
                        },
                        "noiseLevel": "weapon_medium",
                        "scopeOptionsMeters": [50, 100, 200],
                        "staminaCostRatio": 0.0,
                        "chargeProfile": {
                          "stagesSeconds": [0.4],
                          "velocityMultiplierMin": 1.0,
                          "velocityMultiplierMax": 1.2,
                          "damageMultiplierMin": 1.0,
                          "damageMultiplierMax": 1.5,
                          "hasOverchargeSelfDestruct": false
                        },
                        "attacks": [
                          {
                            "attackId": "pulse",
                            "nameZh": "等离子脉冲",
                            "armorPenetration": { "status": "known", "value": 2 },
                            "components": [
                              {
                                "componentId": "direct",
                                "labelZh": "直射脉冲",
                                "componentKind": "direct",
                                "deliveryType": "projectile",
                                "element": "plasma",
                                "pelletCount": 3,
                                "isShrapnel": false,
                                "normalDamage": { "status": "known", "value": 150 },
                                "durableDamage": { "status": "known", "value": 75 },
                                "armorPenetration": { "status": "known", "value": 4 },
                                "armorPenetrationAngles": [4, 4, 3, 0],
                                "demolitionForce": { "status": "known", "value": 20, "sourceId": "src_demo" },
                                "staggerForce": { "status": "known", "value": 25 },
                                "pushForce": { "status": "known", "value": 15 },
                                "projectileMetrics": {
                                  "caliberMm": 10.0,
                                  "velocityMps": 750.0,
                                  "drag": 0.5,
                                  "lifetimeSeconds": 5.0
                                }
                              },
                              {
                                "componentId": "splash",
                                "labelZh": "等离子溅射",
                                "componentKind": "explosive",
                                "deliveryType": "explosion",
                                "element": "explosion",
                                "normalDamage": { "status": "known", "value": 100 },
                                "durableDamage": { "status": "known", "value": 100 },
                                "armorPenetration": { "status": "known", "value": 3 },
                                "innerRadiusMeters": 0.5,
                                "outerRadiusMeters": 1.5,
                                "shockwaveRadiusMeters": 2.5,
                                "explosionFalloffMode": "fast",
                                "inflictedStatusEffects": [
                                  { "statusId": "stun", "labelZh": "眩晕", "value": 0.5 }
                                ]
                              }
                            ]
                          }
                        ]
                      }
                    ]
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        File(contentDir, "weapons/primary/explosive.json").writeText(
            """
            {
              "entries": [
                {
                  "entryId": "hd2.weapon.r36_eruptor",
                  "kind": "weapon",
                  "nameZh": "R-36 爆裂铳",
                  "portraitAssetKey": "wp_r36_eruptor",
                  "sourceId": "src_wiki",
                  "weapon": {
                    "slot": "primary",
                    "weaponClass": "explosive",
                    "weaponTraits": ["重型穿甲", "破片爆炸"],
                    "configurations": [
                      {
                        "configId": "base",
                        "labelZh": "标准弹药",
                        "modelCode": "R-36",
                        "roundType": "mags",
                        "attacks": [
                          {
                            "attackId": "jet_shell",
                            "nameZh": "火箭助推破片弹",
                            "armorPenetration": { "status": "known", "value": 4 }
                          }
                        ]
                      }
                    ]
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        return contentDir to mokoImages
    }

    @Test
    fun `phase 4 generates schema v4 pack with sniper_rifle, weapon_attachments, weaponMaxAp and weapon assets`() {
        val (contentDir, mokoImages) = createPhase4Workspace()
        val root = contentDir.parentFile
        val validated = WikiValidator.loadAndValidate(contentDir, mokoImages)
        val outKt = File(root, "out-kt")
        val outRes = File(root, "out-res")
        WikiGenerator.generate(validated, "1.8.0", "4.0.0", outKt, outRes)

        val manifest =
            json.decodeFromString<WikiManifestOutput>(File(outRes, "manifest.json").readText())
        assertEquals(4, manifest.schemaVersion)
        assertEquals("4.0.0", manifest.packVersion)
        assertEquals("files/wiki/weapon_attachments.json", manifest.weaponAttachmentsPath)
        assertEquals(
            "files/wiki/media_assets/weapons/wp_plas39_accelerator.webp",
            manifest.weaponAssetPaths["wp_plas39_accelerator"],
        )
        assertEquals(
            "files/wiki/media_assets/weapon_attachments/att_reflex_sight.webp",
            manifest.weaponAttachmentAssetPaths["att_reflex_sight"],
        )
        assertTrue(File(outRes, "weapon_attachments.json").isFile)
        assertTrue(File(outRes, "media_assets/weapons/wp_plas39_accelerator.webp").isFile)
        assertTrue(File(outRes, "media_assets/weapon_attachments/att_reflex_sight.webp").isFile)

        val attachmentsOut = json.decodeFromString<WeaponAttachmentsFileOutput>(
            File(outRes, "weapon_attachments.json").readText(),
        )
        assertEquals(4, attachmentsOut.slots.size)
        assertEquals(1, attachmentsOut.attachments.size)
        assertTrue("src_att" in attachmentsOut.sources)

        val index = json.decodeFromString<WikiIndexOutput>(File(outRes, "index.json").readText())
        val plasIndex = index.entries.first { it.entryId == "hd2.weapon.plas39_accelerator" }
        assertEquals("primary", plasIndex.weaponSlot)
        assertEquals("sniper_rifle", plasIndex.weaponClass)
        assertEquals(4, plasIndex.weaponMaxAp)
        assertEquals(listOf("重型穿甲", "连发脉冲"), plasIndex.weaponTraits)
        assertTrue(plasIndex.hasAttachments)
        assertEquals("wp_plas39_accelerator", plasIndex.portraitAssetKey)

        val eruptorIndex = index.entries.first { it.entryId == "hd2.weapon.r36_eruptor" }
        assertEquals(4, eruptorIndex.weaponMaxAp)
        assertFalse(eruptorIndex.hasAttachments)

        val autocannonIndex = index.entries.first { it.entryId == "hd2.stratagem.autocannon" }
        assertNull(autocannonIndex.weaponMaxAp)
        assertFalse(autocannonIndex.hasAttachments)
        assertTrue(autocannonIndex.weaponTraits.isEmpty())

        val weaponShard = json.decodeFromString<WikiDetailShardOutput>(
            File(outRes, "details/weapon.json").readText(),
        )
        assertTrue("src_proc" in weaponShard.sources)
        assertTrue("src_tip" in weaponShard.sources)
        assertTrue("src_demo" in weaponShard.sources)
        val plasDetail = weaponShard.entries.getValue("hd2.weapon.plas39_accelerator").weapon!!
        assertEquals("sniper_rifle", plasDetail.weaponClass)
        assertEquals(1, plasDetail.attachments.size)
        assertEquals(
            3,
            plasDetail.configurations.single().attacks.single().components.first().pelletCount,
        )
    }

    @Test
    fun `rejects invalid weapon and weapon_attachment webp assets`() {
        // 1. weapon webp > 640x640
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            File(contentDir, "assets/weapons/wp_plas39_accelerator.webp")
                .writeBytes(createValidVp8lWebp(800, 400))
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 2. weapon webp > 150 KB
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            File(contentDir, "assets/weapons/wp_plas39_accelerator.webp")
                .writeBytes(createValidVp8lWebp(640, 360, paddingBytes = 160 * 1024))
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 3. svg in assets/weapons
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            File(contentDir, "assets/weapons/bad.svg").writeText("<svg/>")
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 4. attachment webp > 256x256
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            File(contentDir, "assets/weapon_attachments/att_reflex_sight.webp")
                .writeBytes(createValidVp8lWebp(300, 128))
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 5. attachment webp > 60 KB
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            File(contentDir, "assets/weapon_attachments/att_reflex_sight.webp")
                .writeBytes(createValidVp8lWebp(128, 128, paddingBytes = 65 * 1024))
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 6. subdir in assets/weapon_attachments
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            File(contentDir, "assets/weapon_attachments/subdir").mkdirs()
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 7. weapon portraitAssetKey only in portraits, missing from assets/weapons
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace(
                    "\"portraitAssetKey\": \"wp_plas39_accelerator\"",
                    "\"portraitAssetKey\": \"charger_portrait\"",
                ),
            )
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("assets/weapons"))
        }
    }

    @Test
    fun `rejects invalid weapon_attachments definitions and weapon attachment mount references`() {
        // 1. missing rules/weapon_attachments.json when weapon declares attachments
        run {
            val (contentDir, mokoImages) = createPhase4Workspace(includeAttachmentsFile = false)
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 2. weapon references unknown attachmentId
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace(
                    "\"attachmentId\": \"att_reflex_sight\"",
                    "\"attachmentId\": \"att_missing\"",
                ),
            )
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("attachmentId"))
        }
        // 3. weapon references unknown variantId
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace(
                    "\"variantId\": \"default\"",
                    "\"variantId\": \"unknown_variant\"",
                ),
            )
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("variantId"))
        }
        // 4. attachment missing imageAssetKey in assets/weapon_attachments
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val attFile = File(contentDir, "rules/weapon_attachments.json")
            attFile.writeText(
                attFile.readText().replace(
                    "\"imageAssetKey\": \"att_reflex_sight\"",
                    "\"imageAssetKey\": \"missing_att_img\"",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 5. attachment empty variants
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val attFile = File(contentDir, "rules/weapon_attachments.json")
            attFile.writeText(
                attFile.readText().replace(
                    Regex("\"variants\":\\s*\\[.*\\]\\s*\\}", RegexOption.DOT_MATCHES_ALL),
                    "\"variants\": [] }",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 6. attachment invalid slot
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val attFile = File(contentDir, "rules/weapon_attachments.json")
            attFile.writeText(
                attFile.readText().replace(
                    "\"slot\": \"optics\"",
                    "\"slot\": \"invalid_slot\"",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
    }

    @Test
    fun `rejects invalid pelletCount, armorPenetrationAngles, explosion radii, enums, chamberCapacity, staminaCostRatio, and tacticalTips`() {
        // 1. pelletCount < 1
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace("\"pelletCount\": 3", "\"pelletCount\": 0"),
            )
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("pelletCount"))
        }
        // 2. armorPenetrationAngles invalid length (2) and out-of-range value (11)
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace(
                    "\"armorPenetrationAngles\": [4, 4, 3, 0]",
                    "\"armorPenetrationAngles\": [4, 0]",
                ),
            )
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("armorPenetrationAngles"))
        }
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace(
                    "\"armorPenetrationAngles\": [4, 4, 3, 0]",
                    "\"armorPenetrationAngles\": [4, 11, 3, 0]",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 3. outerRadiusMeters > shockwaveRadiusMeters
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace(
                    "\"outerRadiusMeters\": 1.5",
                    "\"outerRadiusMeters\": 3.5",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 4. invalid roundType / noiseLevel / deliveryType / element / explosionFalloffMode
        for ((target, replacement) in listOf(
            "\"roundType\": \"mags\"" to "\"roundType\": \"battery\"",
            "\"noiseLevel\": \"weapon_medium\"" to "\"noiseLevel\": \"ultra_loud\"",
            "\"deliveryType\": \"projectile\"" to "\"deliveryType\": \"laser_beam\"",
            "\"element\": \"plasma\"" to "\"element\": \"void\"",
            "\"explosionFalloffMode\": \"fast\"" to "\"explosionFalloffMode\": \"instant\"",
        )) {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(file.readText().replace(target, replacement))
            assertFailsWith<GradleException>("Expected failure for $replacement") {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 5. negative chamberCapacity and staminaCostRatio
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace("\"chamberCapacity\": 0", "\"chamberCapacity\": -1"),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace("\"staminaCostRatio\": 0.0", "\"staminaCostRatio\": -0.5"),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 6. dead tacticalTips.relatedEntryIds
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace(
                    "\"relatedEntryIds\": [\"hd2.enemy.charger\"]",
                    "\"relatedEntryIds\": [\"hd2.enemy.ghost\"]",
                ),
            )
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("relatedEntryIds"))
        }
        // 7. unregistered procurement.sourceId and tacticalTips.sourceId
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace("\"sourceId\": \"src_proc\"", "\"sourceId\": \"bad_src\""),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        run {
            val (contentDir, mokoImages) = createPhase4Workspace()
            val file = File(contentDir, "weapons/primary/sniper_rifle.json")
            file.writeText(
                file.readText().replace("\"sourceId\": \"src_tip\"", "\"sourceId\": \"bad_src\""),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
    }
}
