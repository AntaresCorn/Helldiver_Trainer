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

class WikiPhase3EnemyValidatorAndGeneratorTest {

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

    private fun createPhase3Workspace(includeDefaults: Boolean = true): Pair<File, File> {
        val root = Files.createTempDirectory("wiki-phase3-test").toFile()
        val contentDir = File(root, "wiki-content").apply { mkdirs() }
        val mokoImages = File(root, "images").apply { mkdirs() }

        File(contentDir, "stratagems").mkdirs()
        File(contentDir, "weapons/primary").mkdirs()
        File(contentDir, "enemies/terminid").mkdirs()
        File(contentDir, "rules").mkdirs()
        File(contentDir, "assets/portraits").mkdirs()
        File(contentDir, "assets/enemy_weapons").mkdirs()
        File(contentDir, "matchups").mkdirs()

        File(mokoImages, "ic_terminid.svg").writeText("<svg/>")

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
                  "sourceId": "src_patch",
                  "title": "Patch Notes 01.001.200",
                  "sourceType": "patch_notes"
                },
                {
                  "sourceId": "src_quote",
                  "title": "Ministry of Truth Field Guide",
                  "sourceType": "official"
                },
                {
                  "sourceId": "src_attack",
                  "title": "Enemy Attack Datamine",
                  "sourceType": "wiki_gg",
                  "url": "https://helldivers.wiki.gg/wiki/Attacks",
                  "license": "CC BY-NC-SA 4.0"
                },
                {
                  "sourceId": "src_tip",
                  "title": "Tactical Tips",
                  "sourceType": "official"
                }
              ]
            }
            """.trimIndent(),
        )

        File(contentDir, "rules/damage_rules.json").writeText(
            """
            {
              "ruleSets": [
                {
                  "patchVersion": "01.001.200",
                  "penetrateMultiplier": 1.0,
                  "equalArmorMultiplier": 0.65,
                  "ricochetMultiplier": 0.0,
                  "sourceId": "src_wiki"
                }
              ]
            }
            """.trimIndent(),
        )

        if (includeDefaults) {
            File(contentDir, "rules/enemy_defaults.json").writeText(
                """
                {
                  "elementalDefaults": [
                    { "elementId": "fire", "labelZh": "火焰", "defaultMultiplier": 1.0 },
                    { "elementId": "acid", "labelZh": "酸液", "defaultMultiplier": 1.0 },
                    { "elementId": "gas", "labelZh": "毒气", "defaultMultiplier": 1.0 }
                  ],
                  "statusBaselines": [
                    {
                      "baselineId": "standard_small",
                      "labelZh": "小型通用基线",
                      "entries": [
                        {
                          "statusId": "fire",
                          "labelZh": "燃烧",
                          "minThreshold": 0.5,
                          "maxThreshold": 1.0,
                          "damageMultiplier": 1.0,
                          "durationMultiplier": 1.0
                        },
                        {
                          "statusId": "stun_1_4",
                          "labelZh": "眩晕 I-IV",
                          "minThreshold": 0.5,
                          "maxThreshold": 1.0,
                          "damageMultiplier": 1.0,
                          "durationMultiplier": 1.0
                        }
                      ]
                    },
                    {
                      "baselineId": "standard_heavy",
                      "labelZh": "重型基线",
                      "entries": [
                        {
                          "statusId": "fire",
                          "labelZh": "燃烧",
                          "minThreshold": 1.0,
                          "maxThreshold": 2.0,
                          "damageMultiplier": 0.8,
                          "durationMultiplier": 1.0
                        }
                      ]
                    }
                  ],
                  "statusFormulaNoteZh": "阈值说明",
                  "partTableFootnotesZh": ["附注1"],
                  "sourceId": "src_wiki"
                }
                """.trimIndent(),
            )
        }

        File(contentDir, "assets/portraits/charger_portrait.webp")
            .writeBytes(createValidVp8lWebp(400, 400))
        File(contentDir, "assets/portraits/spitter_portrait.webp")
            .writeBytes(createValidVp8lWebp(400, 400))
        File(contentDir, "assets/enemy_weapons/charger_charge.webp")
            .writeBytes(createValidVp8lWebp(256, 256))
        File(contentDir, "assets/enemy_weapons/acid_spit.webp")
            .writeBytes(createValidVp8lWebp(256, 256))

        File(contentDir, "weapons/primary/assault_rifle.json").writeText(
            """
            {
              "entries": [
                {
                  "entryId": "hd2.weapon.liberator",
                  "kind": "weapon",
                  "nameZh": "AR-23 解放者",
                  "sourceId": "src_wiki",
                  "weapon": {
                    "slot": "primary",
                    "weaponClass": "assault_rifle",
                    "configurations": [
                      { "configId": "base", "labelZh": "基础" }
                    ]
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        File(contentDir, "enemies/terminid/heavy.json").writeText(
            """
            {
              "entries": [
                {
                  "entryId": "hd2.enemy.charger",
                  "kind": "enemy",
                  "nameZh": "强袭虫",
                  "iconKey": "ic_terminid",
                  "portraitAssetKey": "charger_portrait",
                  "quote": {
                    "textZh": "重甲突击单位。",
                    "attributionZh": "超级地球战术手册",
                    "sourceId": "src_quote"
                  },
                  "overviewZh": "强袭虫简介。",
                  "changeHistory": [
                    {
                      "patchVersion": "01.001.200",
                      "date": "2024-09-17",
                      "changeType": "nerf",
                      "descriptionZh": "降低头部护甲至 AV4。",
                      "sourceId": "src_patch"
                    }
                  ],
                  "sourceId": "src_wiki",
                  "enemy": {
                    "faction": "terminid",
                    "sizeClass": "heavy",
                    "familyKey": "charger",
                    "mainPoolId": "main",
                    "pools": [
                      {
                        "poolId": "main",
                        "labelZh": "主体",
                        "maxHealth": { "status": "known", "value": 2400 },
                        "isMain": true
                      }
                    ],
                    "parts": [
                      {
                        "partId": "head",
                        "nameZh": "头部",
                        "healthPoolRef": "main",
                        "armor": { "status": "known", "value": 4 }
                      }
                    ],
                    "infoboxDescriptionZh": "终结族重装突击单位",
                    "minDifficulty": { "status": "known", "value": 3 },
                    "staggerThreshold": { "status": "known", "value": 50 },
                    "pushThreshold": { "status": "known", "value": 100 },
                    "spawning": {
                      "summaryParagraphs": ["从难度 3 开始出现。"],
                      "spawnTags": ["patrol", "bug_breach"],
                      "difficultyRules": [
                        { "minDifficulty": 3, "textZh": "作为消灭任务目标出现" }
                      ],
                      "sourceId": "src_wiki"
                    },
                    "behavior": {
                      "paragraphs": ["锁定目标后发起直线冲锋。"],
                      "traits": ["重甲冲锋"],
                      "canCallReinforcements": false,
                      "sourceId": "src_wiki"
                    },
                    "elementalProfile": {
                      "useDefaultBaseline": true,
                      "overrides": [
                        { "elementId": "fire", "multiplier": 0.5, "sourceId": "src_wiki" },
                        { "elementId": "acid", "multiplier": 1.25 }
                      ]
                    },
                    "statusEffectProfile": {
                      "baselineId": "standard_small",
                      "overrides": [
                        {
                          "statusId": "fire",
                          "minThreshold": 1.0,
                          "maxThreshold": 2.0,
                          "damageMultiplier": 0.75
                        },
                        {
                          "statusId": "stun_1_4",
                          "durationMultiplier": 0.5
                        },
                        {
                          "statusId": "gloom_haze",
                          "isExtra": true,
                          "labelZh": "阴霾",
                          "minThreshold": 1.0,
                          "maxThreshold": 2.0
                        }
                      ]
                    },
                    "attacks": [
                      {
                        "attackId": "charge_ram",
                        "nameZh": "高速冲撞",
                        "imageAssetKey": "charger_charge",
                        "isPrimary": true,
                        "sourceId": "src_attack",
                        "components": [
                          {
                            "componentId": "impact",
                            "labelZh": "撞击",
                            "damageType": "melee",
                            "standardDamage": { "status": "known", "value": 150 },
                            "durableDamage": { "status": "known", "value": 150 },
                            "armorPenetrationAngles": [4, 4, 4, 0],
                            "staggerForce": { "status": "known", "value": 60 },
                            "pushForce": { "status": "known", "value": 80 },
                            "demolitionForce": { "status": "known", "value": 40 }
                          }
                        ]
                      },
                      {
                        "attackId": "stomp",
                        "nameZh": "重踏",
                        "components": [
                          {
                            "componentId": "slam",
                            "damageType": "melee",
                            "standardDamage": { "status": "known", "value": 90 }
                          }
                        ]
                      }
                    ],
                    "tacticalTips": [
                      {
                        "textZh": "侧向闪避后使用高爆发武器攻击臀部。",
                        "subTips": ["可使用解放者补枪"],
                        "relatedEntryIds": ["hd2.weapon.liberator"],
                        "sourceId": "src_tip"
                      }
                    ]
                  }
                },
                {
                  "entryId": "hd2.enemy.charger_behemoth",
                  "kind": "enemy",
                  "nameZh": "巨兽强袭虫",
                  "iconKey": "ic_terminid",
                  "sourceId": "src_wiki",
                  "enemy": {
                    "faction": "terminid",
                    "sizeClass": "heavy",
                    "familyKey": "charger",
                    "extends": "hd2.enemy.charger",
                    "subFactionZh": "巨兽变种",
                    "minDifficulty": { "status": "known", "value": 6 },
                    "elementalProfile": {
                      "overrides": [
                        { "elementId": "fire", "multiplier": 0.25 }
                      ]
                    },
                    "statusEffectProfile": {
                      "baselineId": "standard_small",
                      "overrides": [
                        {
                          "statusId": "fire",
                          "maxThreshold": 4.0
                        },
                        {
                          "statusId": "gloom_haze",
                          "isExtra": true,
                          "labelZh": "阴霾",
                          "minThreshold": 1.0,
                          "maxThreshold": 3.0
                        }
                      ]
                    },
                    "attacks": [
                      {
                        "attackId": "stomp",
                        "nameZh": "强化重踏",
                        "components": [
                          {
                            "componentId": "slam",
                            "damageType": "explosive",
                            "standardDamage": { "status": "known", "value": 120 },
                            "armorPenetrationAngles": [6, 5, 6],
                            "innerRadiusMeters": 1.0,
                            "outerRadiusMeters": 3.0,
                            "shockwaveRadiusMeters": 5.0
                          },
                          {
                            "componentId": "acid_splash",
                            "damageType": "status",
                            "damageSummaryZh": "3/s（持续4秒）"
                          }
                        ]
                      },
                      {
                        "attackId": "gore",
                        "nameZh": "巨角挑飞",
                        "components": [
                          {
                            "componentId": "horn",
                            "damageType": "melee",
                            "standardDamage": { "status": "known", "value": 180 }
                          }
                        ]
                      }
                    ]
                  }
                },
                {
                  "entryId": "hd2.enemy.charger_spore",
                  "kind": "enemy",
                  "nameZh": "孢子强袭虫",
                  "iconKey": "ic_terminid",
                  "portraitAssetKey": "spitter_portrait",
                  "sourceId": "src_wiki",
                  "enemy": {
                    "faction": "terminid",
                    "sizeClass": "heavy",
                    "familyKey": "charger",
                    "extends": "hd2.enemy.charger",
                    "statusEffectProfile": {
                      "baselineId": "standard_heavy",
                      "overrides": []
                    },
                    "replaceAttacks": true,
                    "attacks": [
                      {
                        "attackId": "spore_burst",
                        "nameZh": "孢子自爆",
                        "imageAssetKey": "acid_spit",
                        "components": [
                          {
                            "componentId": "cloud",
                            "damageType": "gas",
                            "standardDamage": { "status": "known", "value": 200 },
                            "inflictedStatusEffects": ["gas_1_2"]
                          }
                        ]
                      }
                    ],
                    "tacticalTips": [
                      {
                        "textZh": "自带浓雾，击杀后会引发酸液/孢子爆炸。"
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
    fun `phase 3 generates schema v3 pack with enemy defaults, media assets, and inherited enemy details`() {
        val (contentDir, mokoImages) = createPhase3Workspace()
        val root = contentDir.parentFile
        val validated = WikiValidator.loadAndValidate(contentDir, mokoImages)
        val outKt = File(root, "out-kt")
        val outRes = File(root, "out-res")
        WikiGenerator.generate(validated, "1.8.0", "4.0.0", outKt, outRes)

        val manifest =
            json.decodeFromString<WikiManifestOutput>(File(outRes, "manifest.json").readText())
        assertEquals(4, manifest.schemaVersion)
        assertEquals("4.0.0", manifest.packVersion)
        assertEquals("files/wiki/enemy_defaults.json", manifest.enemyDefaultsPath)
        assertEquals(
            "files/wiki/media_assets/portraits/charger_portrait.webp",
            manifest.portraitAssetPaths["charger_portrait"],
        )
        assertEquals(
            "files/wiki/media_assets/enemy_weapons/charger_charge.webp",
            manifest.enemyWeaponAssetPaths["charger_charge"],
        )
        assertTrue(File(outRes, "enemy_defaults.json").isFile)
        assertTrue(File(outRes, "media_assets/portraits/charger_portrait.webp").isFile)
        assertTrue(File(outRes, "media_assets/enemy_weapons/charger_charge.webp").isFile)

        val defaultsOut =
            json.decodeFromString<EnemyDefaultsOutput>(
                File(
                    outRes,
                    "enemy_defaults.json",
                ).readText(),
            )
        assertEquals(3, defaultsOut.elementalDefaults.size)
        assertEquals(2, defaultsOut.statusBaselines.size)
        assertTrue("src_wiki" in defaultsOut.sources)

        val index = json.decodeFromString<WikiIndexOutput>(File(outRes, "index.json").readText())
        val chargerIdx = index.entries.first { it.entryId == "hd2.enemy.charger" }
        assertEquals("charger_portrait", chargerIdx.portraitAssetKey)
        val behemothIdx = index.entries.first { it.entryId == "hd2.enemy.charger_behemoth" }
        assertNull(behemothIdx.portraitAssetKey)

        val enemyShard = json.decodeFromString<WikiDetailShardOutput>(
            File(outRes, "details/enemy.json").readText(),
        )
        // 验证新增字段级 sourceId 均被收集到敌人分片 sources
        assertTrue("src_quote" in enemyShard.sources)
        assertTrue("src_patch" in enemyShard.sources)
        assertTrue("src_attack" in enemyShard.sources)
        assertTrue("src_tip" in enemyShard.sources)

        val chargerDetail = enemyShard.entries.getValue("hd2.enemy.charger")
        assertEquals("charger_portrait", chargerDetail.portraitAssetKey)
        assertEquals("重甲突击单位。", chargerDetail.quote?.textZh)
        assertEquals("强袭虫简介。", chargerDetail.overviewZh)
        assertEquals(1, chargerDetail.changeHistory.size)
        assertNull(chargerDetail.enemy?.subFactionZh)

        // 验证 extends 继承与合并行为
        val behemothDetail = enemyShard.entries.getValue("hd2.enemy.charger_behemoth")
        // 非继承字段不跨 extends 继承
        assertNull(behemothDetail.portraitAssetKey)
        assertNull(behemothDetail.quote)
        assertNull(behemothDetail.overviewZh)
        assertTrue(behemothDetail.changeHistory.isEmpty())

        val behemothEnemy = behemothDetail.enemy!!
        assertEquals("巨兽变种", behemothEnemy.subFactionZh)
        assertEquals(6, behemothEnemy.minDifficulty?.value)
        assertEquals(50, behemothEnemy.staggerThreshold?.value)
        assertEquals(100, behemothEnemy.pushThreshold?.value)
        assertEquals("终结族重装突击单位", behemothEnemy.infoboxDescriptionZh)
        assertEquals(listOf("patrol", "bug_breach"), behemothEnemy.spawning?.spawnTags)
        assertEquals(false, behemothEnemy.behavior?.canCallReinforcements)

        // elementalProfile 按 elementId 合并覆写
        val elemById = behemothEnemy.elementalProfile!!.overrides.associateBy { it.elementId }
        assertEquals(0.25, elemById.getValue("fire").multiplier)
        assertEquals(1.25, elemById.getValue("acid").multiplier)

        // statusEffectProfile 同 baselineId 按 statusId 合并覆写
        assertEquals("standard_small", behemothEnemy.statusEffectProfile!!.baselineId)
        val statusById = behemothEnemy.statusEffectProfile.overrides.associateBy { it.statusId }
        assertEquals(1.0, statusById.getValue("fire").minThreshold)
        assertEquals(4.0, statusById.getValue("fire").maxThreshold)
        assertEquals(0.75, statusById.getValue("fire").damageMultiplier)
        assertEquals(0.5, statusById.getValue("stun_1_4").durationMultiplier)
        assertTrue(statusById.getValue("gloom_haze").isExtra)
        assertEquals("阴霾", statusById.getValue("gloom_haze").labelZh)
        assertEquals(3.0, statusById.getValue("gloom_haze").maxThreshold)

        // attacks replaceAttacks=false 按 attackId 合并追加
        assertEquals(
            listOf("charge_ram", "stomp", "gore"),
            behemothEnemy.attacks.map { it.attackId },
        )
        val stompAttack = behemothEnemy.attacks.first { it.attackId == "stomp" }
        assertEquals("强化重踏", stompAttack.nameZh)
        assertEquals(
            listOf(6, 5, 6),
            stompAttack.components.first { it.componentId == "slam" }.armorPenetrationAngles,
        )
        assertEquals(
            5.0,
            stompAttack.components.first { it.componentId == "slam" }.shockwaveRadiusMeters,
        )
        assertEquals(
            "status",
            stompAttack.components.first { it.componentId == "acid_splash" }.damageType,
        )
        assertEquals(
            "3/s（持续4秒）",
            stompAttack.components.first { it.componentId == "acid_splash" }.damageSummaryZh,
        )

        // tacticalTips replaceTacticalTips=false 且子项为空时继承
        assertEquals(1, behemothEnemy.tacticalTips.size)
        assertEquals(
            listOf("hd2.weapon.liberator"),
            behemothEnemy.tacticalTips.first().relatedEntryIds,
        )

        // spore 切换 baselineId 整体替换、replaceAttacks=true 整表替换、tacticalTips 非空替换
        val sporeEnemy = enemyShard.entries.getValue("hd2.enemy.charger_spore").enemy!!
        assertEquals("standard_heavy", sporeEnemy.statusEffectProfile!!.baselineId)
        assertTrue(sporeEnemy.statusEffectProfile.overrides.isEmpty())
        assertEquals(listOf("spore_burst"), sporeEnemy.attacks.map { it.attackId })
        assertFalse(sporeEnemy.attacks.any { it.attackId == "charge_ram" })
        assertEquals(
            listOf("自带浓雾，击杀后会引发酸液/孢子爆炸。"),
            sporeEnemy.tacticalTips.map { it.textZh },
        )
    }

    @Test
    fun `rejects missing enemy_defaults when enemy declares elementalProfile or statusEffectProfile`() {
        val (contentDir, mokoImages) = createPhase3Workspace(includeDefaults = false)
        val ex = assertFailsWith<GradleException> {
            WikiValidator.loadAndValidate(contentDir, mokoImages)
        }
        assertTrue(ex.message!!.contains("enemy_defaults.json"))
    }

    @Test
    fun `rejects invalid portrait and enemy_weapon webp assets`() {
        // 1. portrait > 640x640
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            File(contentDir, "assets/portraits/charger_portrait.webp")
                .writeBytes(createValidVp8lWebp(700, 400))
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 2. portrait > 150 KB
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            File(contentDir, "assets/portraits/charger_portrait.webp")
                .writeBytes(createValidVp8lWebp(400, 400, paddingBytes = 160 * 1024))
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 3. svg in enemy_weapons
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            File(contentDir, "assets/enemy_weapons/bad.svg").writeText("<svg/>")
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 4. missing portraitAssetKey reference
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace(
                    "\"portraitAssetKey\": \"charger_portrait\"",
                    "\"portraitAssetKey\": \"missing_portrait\"",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 5. missing enemy attack imageAssetKey reference
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace(
                    "\"imageAssetKey\": \"charger_charge\"",
                    "\"imageAssetKey\": \"missing_weapon_img\"",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
    }

    @Test
    fun `rejects invalid armorPenetrationAngles length or range, difficulty out of 1-10, and dead tacticalTips relatedEntryIds`() {
        // 1. armorPenetrationAngles length not in 3..4 (e.g., 2 or 5)
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace(
                    "\"armorPenetrationAngles\": [4, 4, 4, 0]",
                    "\"armorPenetrationAngles\": [4, 0]",
                ),
            )
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("armorPenetrationAngles"))
        }
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace(
                    "\"armorPenetrationAngles\": [4, 4, 4, 0]",
                    "\"armorPenetrationAngles\": [4, 4, 4, 0, 0]",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 2. armorPenetrationAngles value > 10
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace(
                    "\"armorPenetrationAngles\": [4, 4, 4, 0]",
                    "\"armorPenetrationAngles\": [4, 4, 11, 0]",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 3. enemy.minDifficulty out of 1..10
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace(
                    "\"minDifficulty\": { \"status\": \"known\", \"value\": 3 }",
                    "\"minDifficulty\": { \"status\": \"known\", \"value\": 11 }",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 4. spawning.difficultyRules.minDifficulty out of 1..10
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace(
                    "{ \"minDifficulty\": 3, \"textZh\": \"作为消灭任务目标出现\" }",
                    "{ \"minDifficulty\": 0, \"textZh\": \"作为消灭任务目标出现\" }",
                ),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 5. tacticalTips.relatedEntryIds dead link
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace(
                    "\"relatedEntryIds\": [\"hd2.weapon.liberator\"]",
                    "\"relatedEntryIds\": [\"hd2.weapon.does_not_exist\"]",
                ),
            )
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("relatedEntryIds"))
        }
    }

    @Test
    fun `rejects invalid changeType, damageType, statusEffect thresholds, and attack radius`() {
        // 1. invalid changeType
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace("\"changeType\": \"nerf\"", "\"changeType\": \"rework\""),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 2. invalid enemy attack damageType
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            file.writeText(
                file.readText().replace("\"damageType\": \"melee\"", "\"damageType\": \"laser\""),
            )
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 3. status override minThreshold > maxThreshold
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            val updated =
                file.readText().replace("\"minThreshold\": 1.0,", "\"minThreshold\": 3.0,")
            assertTrue(updated != file.readText())
            file.writeText(updated)
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 4. innerRadiusMeters > outerRadiusMeters
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            val updated = file.readText()
                .replace("\"innerRadiusMeters\": 1.0,", "\"innerRadiusMeters\": 5.0,")
            assertTrue(updated != file.readText())
            file.writeText(updated)
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 5. negative shockwaveRadiusMeters
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            val updated = file.readText()
                .replace("\"shockwaveRadiusMeters\": 5.0", "\"shockwaveRadiusMeters\": -1.0")
            assertTrue(updated != file.readText())
            file.writeText(updated)
            assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
        }
        // 6. isExtra status overrides: duplicate baseline statusId, missing labelZh, missing thresholds
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            val updated = file.readText().replace(
                Regex("\"statusId\":\\s*\"gloom_haze\",(\\s*\"isExtra\":\\s*true,\\s*\"labelZh\":\\s*\"阴霾\",\\s*\"minThreshold\":\\s*1\\.0,\\s*\"maxThreshold\":\\s*3\\.0)"),
                "\"statusId\": \"stun_1_4\",$1",
            )
            assertTrue(updated != file.readText())
            file.writeText(updated)
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("isExtra=true"))
        }
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            val updated = file.readText().replace("\"labelZh\": \"阴霾\",", "")
            assertTrue(updated != file.readText())
            file.writeText(updated)
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("labelZh"))
        }
        run {
            val (contentDir, mokoImages) = createPhase3Workspace()
            val file = File(contentDir, "enemies/terminid/heavy.json")
            val updated = file.readText().replace(
                Regex("\"labelZh\":\\s*\"阴霾\",\\s*\"minThreshold\":\\s*1\\.0,"),
                "\"labelZh\": \"阴霾\",",
            )
            assertTrue(updated != file.readText())
            file.writeText(updated)
            val ex = assertFailsWith<GradleException> {
                WikiValidator.loadAndValidate(contentDir, mokoImages)
            }
            assertTrue(ex.message!!.contains("minThreshold"))
        }
    }

    @Test
    fun `real wiki-content enemy_defaults json passes validation and matches expected counts`() {
        val repoContentDir = listOf(File("../wiki-content"), File("wiki-content"))
            .firstOrNull { it.isDirectory }
            ?: return
        val defaultsFile = File(repoContentDir, "rules/enemy_defaults.json")
        val sourcesFile = File(repoContentDir, "sources.json")
        assertTrue(defaultsFile.isFile, "Missing wiki-content/rules/enemy_defaults.json")
        assertTrue(sourcesFile.isFile, "Missing wiki-content/sources.json")

        val tempRoot = Files.createTempDirectory("wiki-real-defaults-test").toFile()
        val tempContent = File(tempRoot, "wiki-content").apply { mkdirs() }
        val tempImages = File(tempRoot, "images").apply { mkdirs() }
        File(tempContent, "rules").mkdirs()
        sourcesFile.copyTo(File(tempContent, "sources.json"), overwrite = true)
        defaultsFile.copyTo(File(tempContent, "rules/enemy_defaults.json"), overwrite = true)

        val validated = WikiValidator.loadAndValidate(tempContent, tempImages)
        val defaults = validated.enemyDefaults!!
        assertEquals(9, defaults.elementalDefaults.size)
        assertEquals(2, defaults.statusBaselines.size)
        val standardSmall = defaults.statusBaselines.first { it.baselineId == "standard_small" }
        assertEquals(17, standardSmall.entries.size)
        val explicitOnly = defaults.statusBaselines.first { it.baselineId == "explicit_only" }
        assertTrue(explicitOnly.entries.isEmpty())
        assertEquals(6, defaults.partTableFootnotesZh.size)
        assertEquals("wikigg_scavenger", defaults.sourceId)
    }
}
