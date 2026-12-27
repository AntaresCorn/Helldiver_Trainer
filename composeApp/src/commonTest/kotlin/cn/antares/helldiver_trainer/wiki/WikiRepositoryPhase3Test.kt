package cn.antares.helldiver_trainer.wiki

import cn.antares.helldiver_trainer.data.wiki.datasource.WikiPackDataSource
import cn.antares.helldiver_trainer.data.wiki.model.ElementalDefault
import cn.antares.helldiver_trainer.data.wiki.model.ElementalMultiplierOverride
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDamageType
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDefaultsPack
import cn.antares.helldiver_trainer.data.wiki.model.EnemyElementalProfile
import cn.antares.helldiver_trainer.data.wiki.model.EnemyStatusEffectProfile
import cn.antares.helldiver_trainer.data.wiki.model.StatusEffectBaseline
import cn.antares.helldiver_trainer.data.wiki.model.StatusEffectDefault
import cn.antares.helldiver_trainer.data.wiki.model.StatusEffectOverride
import cn.antares.helldiver_trainer.data.wiki.model.WeaponClass
import cn.antares.helldiver_trainer.data.wiki.model.WikiChangeType
import cn.antares.helldiver_trainer.data.wiki.model.WikiFactStatus
import cn.antares.helldiver_trainer.data.wiki.model.WikiResult
import cn.antares.helldiver_trainer.data.wiki.model.formatHelldiversDifficulty
import cn.antares.helldiver_trainer.data.wiki.repository.WikiRepositoryImpl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class WikiRepositoryPhase3Test {

    private class FakePackDataSource(
        initialFiles: Map<String, ByteArray>,
        private val readDelayMs: Long = 0L,
    ) : WikiPackDataSource {
        val files = initialFiles.toMutableMap()
        val readCounts = HashMap<String, Int>()

        override suspend fun readBytes(relativePath: String): ByteArray {
            readCounts[relativePath] = (readCounts[relativePath] ?: 0) + 1
            if (readDelayMs > 0L) delay(readDelayMs.milliseconds)
            return files[relativePath] ?: error("Missing file: $relativePath")
        }
    }

    private fun phase3Files(): MutableMap<String, ByteArray> = mutableMapOf(
        "files/wiki/manifest.json" to """
            {
              "schemaVersion": 4,
              "packVersion": "4.0.0",
              "generatedFromAppVersion": "1.10.0",
              "entryCount": 2,
              "indexPath": "files/wiki/index.json",
              "detailPaths": {
                "stratagem": "files/wiki/details/stratagem.json",
                "weapon": "files/wiki/details/weapon.json",
                "enemy": "files/wiki/details/enemy.json"
              },
              "enemyDefaultsPath": "files/wiki/enemy_defaults.json",
              "portraitAssetPaths": {
                "charger_portrait": "files/wiki/media_assets/portraits/charger_portrait.webp"
              },
              "enemyWeaponAssetPaths": {
                "charger_charge": "files/wiki/media_assets/enemy_weapons/charger_charge.webp"
              },
              "weaponAttachmentsPath": "files/wiki/weapon_attachments.json",
              "weaponAssetPaths": {
                "wp_ar23_liberator": "files/wiki/media_assets/weapons/wp_ar23_liberator.webp"
              },
              "weaponAttachmentAssetPaths": {
                "att_reflex_sight": "files/wiki/media_assets/weapon_attachments/att_reflex_sight.webp"
              }
            }
        """.trimIndent().encodeToByteArray(),
        "files/wiki/index.json" to """
            {
              "entries": [
                {
                  "entryId": "hd2.enemy.charger",
                  "kind": "enemy",
                  "nameZh": "强袭虫",
                  "portraitAssetKey": "charger_portrait",
                  "enemyFaction": "terminid",
                  "enemySizeClass": "heavy",
                  "normalizedNameZh": "强袭虫",
                  "normalizedNameZhCompact": "强袭虫"
                },
                {
                  "entryId": "hd2.weapon.liberator",
                  "kind": "weapon",
                  "nameZh": "AR-23 解放者",
                  "portraitAssetKey": "wp_ar23_liberator",
                  "weaponSlot": "primary",
                  "weaponClass": "assault_rifle",
                  "weaponMaxAp": 2,
                  "weaponTraits": ["制式"],
                  "hasAttachments": true,
                  "normalizedNameZh": "ar23 解放者",
                  "normalizedNameZhCompact": "ar23解放者"
                }
              ],
              "relations": []
            }
        """.trimIndent().encodeToByteArray(),
        "files/wiki/details/weapon.json" to """
            {
              "kind": "weapon",
              "entries": {
                "hd2.weapon.liberator": {
                  "entryId": "hd2.weapon.liberator",
                  "kind": "weapon",
                  "nameZh": "AR-23 解放者",
                  "portraitAssetKey": "wp_ar23_liberator",
                  "sourceId": "src_wpn",
                  "verifiedPatch": "01.003.000",
                  "weapon": {
                    "slot": "primary",
                    "weaponClass": "assault_rifle",
                    "weaponTraits": ["制式"],
                    "procurement": {
                      "sourceZh": "免费战争债券《绝地潜兵动员》第 1 页",
                      "warbondNameZh": "绝地潜兵动员",
                      "warbondPage": 1,
                      "costTextZh": "免费（初始装备）",
                      "currencyType": "free",
                      "costAmount": 0
                    },
                    "functionalityParagraphs": ["均衡的全自动突击步枪。"],
                    "knownIssues": ["暂无已知问题。"],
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
                        "configId": "base",
                        "labelZh": "默认配置",
                        "roundType": "mags",
                        "chamberCapacity": 1,
                        "startingReserve": { "status": "known", "value": 8 },
                        "maxReserve": { "status": "known", "value": 8 },
                        "reloadTimeSeconds": { "status": "known", "value": 2.4, "unit": "seconds" },
                        "tacticalReloadTimeSeconds": { "status": "known", "value": 1.8, "unit": "seconds" },
                        "ergonomics": { "status": "known", "value": 60 },
                        "sway": { "status": "known", "value": 1.0 },
                        "recoilPanel": { "status": "known", "value": 15 },
                        "recoilProfile": { "driftX": 7.0, "climbY": 20.0 },
                        "noiseLevel": "weapon_medium",
                        "scopeOptionsMeters": [25, 50, 100],
                        "attacks": [
                          {
                            "attackId": "std",
                            "nameZh": "标准弹药",
                            "damage": { "status": "known", "value": 80 },
                            "armorPenetration": { "status": "known", "value": 2 },
                            "components": [
                              {
                                "componentId": "proj",
                                "labelZh": "弹头直击",
                                "componentKind": "direct",
                                "deliveryType": "projectile",
                                "element": "ballistic",
                                "pelletCount": 1,
                                "isShrapnel": false,
                                "normalDamage": { "status": "known", "value": 80 },
                                "durableDamage": { "status": "known", "value": 17 },
                                "armorPenetration": { "status": "known", "value": 2 },
                                "projectileMetrics": { "caliberMm": 5.5, "velocityMps": 900.0 }
                              }
                            ]
                          }
                        ]
                      }
                    ]
                  }
                }
              },
              "sources": {
                "src_wpn": { "sourceId": "src_wpn", "title": "Weapons", "sourceType": "wiki_gg" }
              }
            }
        """.trimIndent().encodeToByteArray(),
        "files/wiki/details/enemy.json" to """
            {
              "kind": "enemy",
              "entries": {
                "hd2.enemy.charger": {
                  "entryId": "hd2.enemy.charger",
                  "kind": "enemy",
                  "nameZh": "强袭虫",
                  "portraitAssetKey": "charger_portrait",
                  "quote": {
                    "textZh": "厚重的甲壳使它成为正面推进的噩梦。",
                    "attributionZh": "战场手册",
                    "sourceId": "src_enemy"
                  },
                  "overviewZh": "终结族重装冲锋单位。",
                  "changeHistory": [
                    {
                      "patchVersion": "01.001.200",
                      "date": "2024-12-01",
                      "changeType": "nerf",
                      "descriptionZh": "头部生命值下调。"
                    }
                  ],
                  "sourceId": "src_enemy",
                  "verifiedPatch": "01.001.200",
                  "enemy": {
                    "faction": "terminid",
                    "sizeClass": "heavy",
                    "familyKey": "charger",
                    "subFactionZh": "常规虫群",
                    "infoboxDescriptionZh": "大型四足重甲虫类。",
                    "minDifficulty": { "status": "known", "value": 3 },
                    "staggerThreshold": { "status": "known", "value": 30 },
                    "pushThreshold": { "status": "known", "value": 50 },
                    "spawning": {
                      "summaryParagraphs": ["从难度 3 起作为重甲单位出现。"],
                      "spawnTags": ["heavy_patrol", "bug_breach"],
                      "difficultyRules": [
                        { "minDifficulty": 3, "textZh": "作为消灭目标出现" },
                        { "minDifficulty": 4, "textZh": "加入巡逻队与虫巢守卫" }
                      ]
                    },
                    "behavior": {
                      "paragraphs": ["锁定目标后发起高速直线冲锋。"],
                      "traits": ["重甲冲锋", "高速转向受限"],
                      "canCallReinforcements": false
                    },
                    "elementalProfile": {
                      "useDefaultBaseline": true,
                      "overrides": [
                        { "elementId": "fire", "multiplier": 1.5 }
                      ]
                    },
                    "statusEffectProfile": {
                      "baselineId": "standard_heavy",
                      "overrides": [
                        { "statusId": "stun", "minThreshold": 2.0, "maxThreshold": 4.0 },
                        { "statusId": "emp_slow", "isExtra": true, "labelZh": "电磁减速", "minThreshold": 1.0, "maxThreshold": 2.0, "immune": false }
                      ]
                    },
                    "attacks": [
                      {
                        "attackId": "charge_ram",
                        "nameZh": "冲撞",
                        "imageAssetKey": "charger_charge",
                        "isPrimary": true,
                        "components": [
                          {
                            "componentId": "ram_hit",
                            "damageType": "melee",
                            "standardDamage": { "status": "known", "value": 350 },
                            "armorPenetrationAngles": [4, 4, 4, 0],
                            "staggerForce": { "status": "known", "value": 40 }
                          }
                        ]
                      }
                    ],
                    "tacticalTips": [
                      {
                        "textZh": "使用反坦克武器命中头部可直接击杀。",
                        "subTips": ["侧身闪避冲锋后打击尾部臀部。"],
                        "relatedEntryIds": ["hd2.stratagem.eat"]
                      }
                    ],
                    "parts": [
                      { "partId": "head", "nameZh": "头部", "armor": { "status": "known", "value": 4 } }
                    ]
                  }
                }
              },
              "sources": {
                "src_enemy": { "sourceId": "src_enemy", "title": "Enemies", "sourceType": "wiki_gg" }
              }
            }
        """.trimIndent().encodeToByteArray(),
        "files/wiki/enemy_defaults.json" to """
            {
              "elementalDefaults": [
                { "elementId": "fire", "labelZh": "火焰", "defaultMultiplier": 1.0 },
                { "elementId": "arc", "labelZh": "电击", "defaultMultiplier": 1.0 }
              ],
              "statusBaselines": [
                {
                  "baselineId": "standard_heavy",
                  "labelZh": "重型通用基线",
                  "entries": [
                    { "statusId": "fire", "labelZh": "燃烧", "minThreshold": 0.5, "maxThreshold": 1.0 },
                    { "statusId": "stun", "labelZh": "眩晕", "minThreshold": 1.0, "maxThreshold": 2.0 }
                  ]
                }
              ],
              "statusFormulaNoteZh": "按累积强度触发。",
              "partTableFootnotesZh": ["部位血量独立结算。"],
              "sources": {
                "src_defaults": { "sourceId": "src_defaults", "title": "Defaults", "sourceType": "wiki_gg" }
              }
            }
        """.trimIndent().encodeToByteArray(),
        "files/wiki/media_assets/portraits/charger_portrait.webp" to byteArrayOf(
            0x52,
            0x49,
            0x46,
            0x46,
        ),
        "files/wiki/media_assets/enemy_weapons/charger_charge.webp" to byteArrayOf(
            0x57,
            0x45,
            0x42,
            0x50,
        ),
        "files/wiki/weapon_attachments.json" to """
            {
              "slots": [
                { "slotId": "optics", "labelZh": "瞄准镜", "order": 1 }
              ],
              "attachments": [
                {
                  "attachmentId": "att_reflex_sight",
                  "slot": "optics",
                  "nameZh": "反射瞄准镜",
                  "nameEn": "Reflex Sight",
                  "descriptionZh": "红点瞄具",
                  "imageAssetKey": "att_reflex_sight",
                  "sourceId": "src_att",
                  "variants": [
                    {
                      "variantId": "default",
                      "ergonomicsDelta": "-1",
                      "opticRangeMeters": "25m / 50m / 100m"
                    }
                  ]
                }
              ]
            }
        """.trimIndent().encodeToByteArray(),
        "files/wiki/media_assets/weapons/wp_ar23_liberator.webp" to byteArrayOf(
            0x57,
            0x50,
            0x4E,
            0x34,
        ),
        "files/wiki/media_assets/weapon_attachments/att_reflex_sight.webp" to byteArrayOf(
            0x41,
            0x54,
            0x54,
            0x34,
        ),
    )

    @Test
    fun `getEnemyDefaults deduplicates concurrent reads and recovers after error`() = runTest {
        val files = phase3Files()
        val ds = FakePackDataSource(files, readDelayMs = 20L)
        val repo = WikiRepositoryImpl(ds)

        ds.files["files/wiki/enemy_defaults.json"] = "{ invalid".encodeToByteArray()
        assertIs<WikiResult.ReadError>(repo.getEnemyDefaults())

        ds.files["files/wiki/enemy_defaults.json"] =
            phase3Files().getValue("files/wiki/enemy_defaults.json")
        val results = (1..6).map {
            async { repo.getEnemyDefaults() }
        }.awaitAll()

        assertTrue(results.all { it is WikiResult.Success })
        assertEquals(2, ds.readCounts["files/wiki/enemy_defaults.json"])
        val pack = (results.first() as WikiResult.Success).data
        assertEquals(2, pack.elementalDefaults.size)
        assertEquals(1, pack.statusBaselines.size)
        assertEquals("按累积强度触发。", pack.statusFormulaNoteZh)
    }

    @Test
    fun `getEnemyDefaults returns Missing when manifest lacks enemyDefaultsPath`() = runTest {
        val files = phase3Files()
        files["files/wiki/manifest.json"] = """
            {
              "schemaVersion": 4,
              "packVersion": "4.0.0",
              "generatedFromAppVersion": "1.10.0",
              "entryCount": 1,
              "indexPath": "files/wiki/index.json",
              "detailPaths": {
                "enemy": "files/wiki/details/enemy.json"
              }
            }
        """.trimIndent().encodeToByteArray()
        val repo = WikiRepositoryImpl(FakePackDataSource(files))
        assertIs<WikiResult.Missing>(repo.getEnemyDefaults())
    }

    @Test
    fun `readPortraitImageBytes and readEnemyWeaponImageBytes cache, deduplicate, and recover`() =
        runTest {
            val files = phase3Files()
            val ds = FakePackDataSource(files, readDelayMs = 15L)
            val repo = WikiRepositoryImpl(ds)

            assertIs<WikiResult.Missing>(repo.readPortraitImageBytes("unknown_portrait"))
            assertIs<WikiResult.Missing>(repo.readEnemyWeaponImageBytes("unknown_weapon"))

            ds.files["files/wiki/media_assets/portraits/charger_portrait.webp"] = byteArrayOf()
            assertIs<WikiResult.ReadError>(repo.readPortraitImageBytes("charger_portrait"))

            ds.files["files/wiki/media_assets/portraits/charger_portrait.webp"] =
                phase3Files().getValue("files/wiki/media_assets/portraits/charger_portrait.webp")
            val portraitResults = (1..4).map {
                async { repo.readPortraitImageBytes("charger_portrait") }
            }.awaitAll()
            assertTrue(portraitResults.all { it is WikiResult.Success })
            assertEquals(
                2,
                ds.readCounts["files/wiki/media_assets/portraits/charger_portrait.webp"],
            )
            assertContentEquals(
                byteArrayOf(0x52, 0x49, 0x46, 0x46),
                (portraitResults.first() as WikiResult.Success).data,
            )

            val weaponResults = (1..4).map {
                async { repo.readEnemyWeaponImageBytes("charger_charge") }
            }.awaitAll()
            assertTrue(weaponResults.all { it is WikiResult.Success })
            assertEquals(
                1,
                ds.readCounts["files/wiki/media_assets/enemy_weapons/charger_charge.webp"],
            )
            assertContentEquals(
                byteArrayOf(0x57, 0x45, 0x42, 0x50),
                (weaponResults.first() as WikiResult.Success).data,
            )
        }

    @Test
    fun `schemaVersion 4 enemy detail deserializes all new fields and difficulty formatter works`() =
        runTest {
            val repo = WikiRepositoryImpl(FakePackDataSource(phase3Files()))
            val bundle = assertIs<WikiResult.Success<*>>(repo.getEntry("hd2.enemy.charger")).data
                    as cn.antares.helldiver_trainer.data.wiki.model.WikiEntryBundle
            val detail = bundle.detail
            assertEquals("charger_portrait", detail.portraitAssetKey)
            assertEquals("战场手册", detail.quote?.attributionZh)
            assertEquals("终结族重装冲锋单位。", detail.overviewZh)
            assertEquals(WikiChangeType.NERF, detail.changeHistory.single().changeType)

            val enemy = assertNotNull(detail.enemy)
            assertEquals("常规虫群", enemy.subFactionZh)
            assertEquals(WikiFactStatus.KNOWN, enemy.minDifficulty?.status)
            assertEquals(3, enemy.minDifficulty?.value)
            assertEquals(30, enemy.staggerThreshold?.value)
            assertEquals(50, enemy.pushThreshold?.value)
            assertEquals(false, enemy.behavior?.canCallReinforcements)
            assertEquals(
                EnemyDamageType.MELEE,
                enemy.attacks.single().components.single().damageType,
            )
            assertEquals(1, enemy.tacticalTips.size)

            assertEquals("1 - 易如反掌", formatHelldiversDifficulty(1))
            assertEquals("3 - 中等", formatHelldiversDifficulty(3))
            assertEquals("10 - 超级绝地潜兵", formatHelldiversDifficulty(10))
            assertEquals("99", formatHelldiversDifficulty(99))
        }

    @Test
    fun `resolveElementalMultipliers and resolveStatusEffects merge overrides without fabricating null profiles`() {
        val pack = EnemyDefaultsPack(
            elementalDefaults = listOf(
                ElementalDefault("fire", "火焰", 1.0),
                ElementalDefault("arc", "电击", 1.0),
            ),
            statusBaselines = listOf(
                StatusEffectBaseline(
                    baselineId = "standard_heavy",
                    labelZh = "重型基线",
                    entries = listOf(
                        StatusEffectDefault("fire", "燃烧", 0.5, 1.0, 1.0, 1.0),
                        StatusEffectDefault("stun", "眩晕", 1.0, 2.0, 1.0, 1.0),
                    ),
                ),
            ),
        )

        // null profile 严禁臆造默认值
        assertTrue(pack.resolveElementalMultipliers(null).isEmpty())
        assertTrue(pack.resolveStatusEffects(null).isEmpty())

        val resolvedElementals = pack.resolveElementalMultipliers(
            EnemyElementalProfile(
                useDefaultBaseline = true,
                overrides = listOf(ElementalMultiplierOverride("fire", 1.5)),
            ),
        )
        assertEquals(2, resolvedElementals.size)
        val fire = resolvedElementals.first { it.elementId == "fire" }
        assertEquals(1.5, fire.multiplier)
        assertTrue(fire.isCustom)
        val arc = resolvedElementals.first { it.elementId == "arc" }
        assertEquals(1.0, arc.multiplier)
        assertFalse(arc.isCustom)

        val customOnlyElementals = pack.resolveElementalMultipliers(
            EnemyElementalProfile(
                useDefaultBaseline = false,
                overrides = listOf(ElementalMultiplierOverride("fire", 2.0)),
            ),
        )
        assertEquals(1, customOnlyElementals.size)
        assertEquals("火焰", customOnlyElementals.single().labelZh)
        assertEquals(2.0, customOnlyElementals.single().multiplier)

        val resolvedStatuses = pack.resolveStatusEffects(
            EnemyStatusEffectProfile(
                baselineId = "standard_heavy",
                overrides = listOf(
                    StatusEffectOverride(statusId = "stun", minThreshold = 2.0, maxThreshold = 4.0),
                    StatusEffectOverride(
                        statusId = "emp_slow",
                        isExtra = true,
                        labelZh = "电磁减速",
                        minThreshold = 1.0,
                        maxThreshold = 2.0,
                        immune = true,
                    ),
                ),
            ),
        )
        assertEquals(3, resolvedStatuses.size)
        val baseFireStatus = resolvedStatuses[0]
        assertFalse(baseFireStatus.isCustom)
        assertFalse(baseFireStatus.isExtra)

        val stunRow = resolvedStatuses[1]
        assertTrue(stunRow.isCustom)
        assertFalse(stunRow.isExtra)
        assertEquals(2.0, stunRow.minThreshold)
        assertEquals(4.0, stunRow.maxThreshold)

        val extraRow = resolvedStatuses[2]
        assertTrue(extraRow.isCustom)
        assertTrue(extraRow.isExtra)
        assertTrue(extraRow.immune)
        assertEquals("电磁减速", extraRow.labelZh)
    }

    @Test
    fun `getWeaponAttachments deduplicates concurrent loads and recovers after error`() = runTest {
        val files = phase3Files()
        val ds = FakePackDataSource(files, readDelayMs = 20L)
        val repo = WikiRepositoryImpl(ds)

        ds.files["files/wiki/weapon_attachments.json"] = "{ invalid".encodeToByteArray()
        assertIs<WikiResult.ReadError>(repo.getWeaponAttachments())

        ds.files["files/wiki/weapon_attachments.json"] =
            phase3Files().getValue("files/wiki/weapon_attachments.json")
        val results = (1..6).map {
            async { repo.getWeaponAttachments() }
        }.awaitAll()

        assertTrue(results.all { it is WikiResult.Success })
        assertEquals(2, ds.readCounts["files/wiki/weapon_attachments.json"])
        val pack = (results.first() as WikiResult.Success).data
        assertEquals(1, pack.slots.size)
        assertEquals("反射瞄准镜", pack.attachments.single().nameZh)
        assertEquals("-1", pack.attachments.single().variants.single().ergonomicsDelta)
    }

    @Test
    fun `readWeaponImageBytes, readWeaponAttachmentImageBytes and portrait fallback to weaponAssetPaths work`() =
        runTest {
            val files = phase3Files()
            val ds = FakePackDataSource(files, readDelayMs = 15L)
            val repo = WikiRepositoryImpl(ds)

            assertIs<WikiResult.Missing>(repo.readWeaponImageBytes("unknown_wp"))
            assertIs<WikiResult.Missing>(repo.readWeaponAttachmentImageBytes("unknown_att"))

            // readPortraitImageBytes 自动回退读取 weaponAssetPaths 并与 readWeaponImageBytes 共享缓存
            val fallbackPortrait = assertIs<WikiResult.Success<ByteArray>>(
                repo.readPortraitImageBytes("wp_ar23_liberator"),
            )
            assertContentEquals(byteArrayOf(0x57, 0x50, 0x4E, 0x34), fallbackPortrait.data)
            val directWeapon = assertIs<WikiResult.Success<ByteArray>>(
                repo.readWeaponImageBytes("wp_ar23_liberator"),
            )
            assertContentEquals(byteArrayOf(0x57, 0x50, 0x4E, 0x34), directWeapon.data)
            assertEquals(
                1,
                ds.readCounts["files/wiki/media_assets/weapons/wp_ar23_liberator.webp"],
            )

            val attRes = assertIs<WikiResult.Success<ByteArray>>(
                repo.readWeaponAttachmentImageBytes("att_reflex_sight"),
            )
            assertContentEquals(byteArrayOf(0x41, 0x54, 0x54, 0x34), attRes.data)
            assertEquals(
                1,
                ds.readCounts["files/wiki/media_assets/weapon_attachments/att_reflex_sight.webp"],
            )
        }

    @Test
    fun `schemaVersion 4 weapon detail deserializes procurement, config, metrics and attachments`() =
        runTest {
            val repo = WikiRepositoryImpl(FakePackDataSource(phase3Files()))
            val bundle = assertIs<WikiResult.Success<*>>(repo.getEntry("hd2.weapon.liberator")).data
                    as cn.antares.helldiver_trainer.data.wiki.model.WikiEntryBundle
            val weapon = assertNotNull(bundle.detail.weapon)
            assertEquals(WeaponClass.ASSAULT_RIFLE, weapon.weaponClass)
            assertEquals(listOf("制式"), weapon.weaponTraits)
            assertEquals("绝地潜兵动员", weapon.procurement?.warbondNameZh)
            assertEquals(1, weapon.attachments.size)
            assertEquals("att_reflex_sight", weapon.attachments.single().attachmentId)

            val cfg = weapon.configurations.single()
            assertEquals(60, cfg.ergonomics.value)
            assertEquals(2.4, cfg.reloadTimeSeconds.value)
            assertEquals(listOf(25, 50, 100), cfg.scopeOptionsMeters)
            assertEquals(20.0, cfg.recoilProfile?.climbY)
            assertEquals(5.5, cfg.attacks.single().components.single().projectileMetrics?.caliberMm)
        }
}
