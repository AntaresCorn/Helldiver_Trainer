package cn.antares.helldiver_trainer.wiki.assistant

import cn.antares.helldiver_trainer.data.wiki.assistant.WikiQuestionIntent
import cn.antares.helldiver_trainer.data.wiki.assistant.WikiQuestionParser
import cn.antares.helldiver_trainer.data.wiki.model.EnemyDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyFaction
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartDetail
import cn.antares.helldiver_trainer.data.wiki.model.EnemyPartState
import cn.antares.helldiver_trainer.data.wiki.model.EnemySizeClass
import cn.antares.helldiver_trainer.data.wiki.model.NormalizedTextPair
import cn.antares.helldiver_trainer.data.wiki.model.RecommendationGoal
import cn.antares.helldiver_trainer.data.wiki.model.StratagemCategory
import cn.antares.helldiver_trainer.data.wiki.model.WeaponClass
import cn.antares.helldiver_trainer.data.wiki.model.WeaponSlot
import cn.antares.helldiver_trainer.data.wiki.model.WikiDirection
import cn.antares.helldiver_trainer.data.wiki.model.WikiFact
import cn.antares.helldiver_trainer.data.wiki.model.WikiFactStatus
import cn.antares.helldiver_trainer.data.wiki.model.WikiIndexItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiQuestionParserTest {

    private fun sampleIndex(): List<WikiIndexItem> = listOf(
        WikiIndexItem(
            entryId = "hd2.stratagem.eagle_500kg_bomb",
            kind = WikiKind.STRATAGEM,
            nameZh = "“飞鹰”500KG炸弹",
            nameEn = "Eagle 500kg Bomb",
            summary = "投下高当量 500KG 航弹，对重甲目标与虫巢/制造厂造成毁灭性打击。",
            stratagemCategory = StratagemCategory.EAGLE,
            directions = listOf(
                WikiDirection.UP,
                WikiDirection.RIGHT,
                WikiDirection.DOWN,
                WikiDirection.DOWN,
                WikiDirection.DOWN,
            ),
            normalizedNameZh = "飞鹰500kg炸弹",
            normalizedNameZhCompact = "飞鹰500kg炸弹",
            normalizedNameEn = "eagle 500kg bomb",
            normalizedNameEnCompact = "eagle500kgbomb",
            normalizedAliases = listOf(
                NormalizedTextPair("500kg", "500kg"),
                NormalizedTextPair("飞鹰500kg", "飞鹰500kg"),
            ),
        ),
        WikiIndexItem(
            entryId = "hd2.stratagem.eagle_airstrike",
            kind = WikiKind.STRATAGEM,
            nameZh = "“飞鹰”空袭",
            nameEn = "Eagle Airstrike",
            stratagemCategory = StratagemCategory.EAGLE,
            directions = listOf(
                WikiDirection.UP,
                WikiDirection.RIGHT,
                WikiDirection.DOWN,
                WikiDirection.RIGHT,
            ),
            normalizedNameZh = "飞鹰空袭",
            normalizedNameZhCompact = "飞鹰空袭",
            normalizedNameEn = "eagle airstrike",
            normalizedNameEnCompact = "eagleairstrike",
            normalizedAliases = listOf(NormalizedTextPair("飞鹰空袭", "飞鹰空袭")),
        ),
        WikiIndexItem(
            entryId = "hd2.stratagem.autocannon",
            kind = WikiKind.STRATAGEM,
            nameZh = "机炮",
            nameEn = "AC-8 Autocannon",
            stratagemCategory = StratagemCategory.SUPPORT_WEAPON,
            directions = listOf(
                WikiDirection.DOWN,
                WikiDirection.LEFT,
                WikiDirection.DOWN,
                WikiDirection.UP,
                WikiDirection.UP,
                WikiDirection.RIGHT,
            ),
            normalizedNameZh = "机炮",
            normalizedNameZhCompact = "机炮",
            normalizedNameEn = "ac8 autocannon",
            normalizedNameEnCompact = "ac8autocannon",
            normalizedAliases = listOf(
                NormalizedTextPair("机炮", "机炮"),
                NormalizedTextPair("autocannon", "autocannon"),
            ),
        ),
        WikiIndexItem(
            entryId = "hd2.weapon.liberator",
            kind = WikiKind.WEAPON,
            nameZh = "AR-23 解放者",
            nameEn = "AR-23 Liberator",
            weaponSlot = WeaponSlot.PRIMARY,
            weaponClass = WeaponClass.ASSAULT_RIFLE,
            modelCodes = listOf("AR-23"),
            normalizedNameZh = "ar23 解放者",
            normalizedNameZhCompact = "ar23解放者",
            normalizedModelCodes = listOf(NormalizedTextPair("ar23", "ar23")),
            normalizedAliases = listOf(NormalizedTextPair("解放者", "解放者")),
        ),
        WikiIndexItem(
            entryId = "hd2.weapon.liberator_penetrator",
            kind = WikiKind.WEAPON,
            nameZh = "AR-23P 穿甲解放者",
            nameEn = "AR-23P Liberator Penetrator",
            weaponSlot = WeaponSlot.PRIMARY,
            weaponClass = WeaponClass.ASSAULT_RIFLE,
            modelCodes = listOf("AR-23P"),
            normalizedNameZh = "ar23p 穿甲解放者",
            normalizedNameZhCompact = "ar23p穿甲解放者",
            normalizedModelCodes = listOf(NormalizedTextPair("ar23p", "ar23p")),
            normalizedAliases = listOf(NormalizedTextPair("穿甲解放者", "穿甲解放者")),
        ),
        WikiIndexItem(
            entryId = "hd2.enemy.charger",
            kind = WikiKind.ENEMY,
            nameZh = "强袭虫",
            nameEn = "Charger",
            enemyFaction = EnemyFaction.TERMINID,
            enemySizeClass = EnemySizeClass.HEAVY,
            normalizedNameZh = "强袭虫",
            normalizedNameZhCompact = "强袭虫",
            normalizedAliases = listOf(NormalizedTextPair("牛", "牛")),
        ),
        WikiIndexItem(
            entryId = "hd2.enemy.charger_behemoth",
            kind = WikiKind.ENEMY,
            nameZh = "巨兽强袭虫",
            nameEn = "Charger Behemoth",
            enemyFaction = EnemyFaction.TERMINID,
            enemySizeClass = EnemySizeClass.HEAVY,
            normalizedNameZh = "巨兽强袭虫",
            normalizedNameZhCompact = "巨兽强袭虫",
        ),
    )

    @Test
    fun parsesStratagemDirectionQuestionFromNaturalLanguage() {
        val parser = WikiQuestionParser(sampleIndex())
        val parsed = parser.parse("飞鹰空袭怎么按")

        assertEquals(WikiQuestionIntent.DIRECTIONS, parsed.intent)
        assertEquals(1, parsed.entityGroups.size)
        assertEquals(
            listOf("hd2.stratagem.eagle_airstrike"),
            parsed.entityGroups.first().candidates.map { it.entryId },
        )
    }

    @Test
    fun parsesAutocannonAttributeQuestion() {
        val parser = WikiQuestionParser(sampleIndex())
        val parsed = parser.parse("机炮弹匣多少，穿甲怎么样")

        assertEquals(WikiQuestionIntent.ATTRIBUTE, parsed.intent)
        assertEquals(
            listOf("hd2.stratagem.autocannon"),
            parsed.entityGroups.first().candidates.map { it.entryId },
        )
    }

    @Test
    fun groupsFamilyVariantsForLiberatorOnSingleQueryAndCompareQuery() {
        val parser = WikiQuestionParser(sampleIndex())

        val singleParsed = parser.parse("解放者弹匣多少")
        assertEquals(WikiQuestionIntent.ATTRIBUTE, singleParsed.intent)
        val ids = singleParsed.entityGroups.first().candidates.map { it.entryId }
        assertEquals(listOf("hd2.weapon.liberator", "hd2.weapon.liberator_penetrator"), ids)

        val compareParsed = parser.parse("两把解放者的弹匣差多少")
        assertEquals(WikiQuestionIntent.COMPARE, compareParsed.intent)
        assertEquals(2, compareParsed.entityGroups.first().candidates.size)
    }

    @Test
    fun avoidsSingleCharNoiseAndResolvesPartIdFromEnemyContext() {
        val parser = WikiQuestionParser(sampleIndex())
        val noiseQuery = parser.parse("牛逼的武器有什么")
        assertTrue(noiseQuery.entityGroups.isEmpty())

        val enemy = EnemyDetail(
            faction = EnemyFaction.TERMINID,
            sizeClass = EnemySizeClass.HEAVY,
            familyKey = "charger",
            parts = listOf(
                EnemyPartDetail(
                    partId = "head",
                    nameZh = "头部甲壳",
                    armor = WikiFact(WikiFactStatus.KNOWN, 4),
                ),
                EnemyPartDetail(
                    partId = "left_front_leg_plate",
                    nameZh = "前腿外甲",
                    armor = WikiFact(WikiFactStatus.KNOWN, 4),
                ),
                EnemyPartDetail(
                    partId = "left_front_leg_flesh",
                    nameZh = "腿部血肉",
                    armor = WikiFact(WikiFactStatus.KNOWN, 2),
                    protectedByPartIds = listOf("left_front_leg_plate"),
                ),
            ),
        )

        val recParsed = parser.parse("强袭虫破甲后用什么打前腿")
        assertEquals(WikiQuestionIntent.RECOMMEND, recParsed.intent)
        assertEquals(EnemyPartState.BROKEN, recParsed.requestedPartState)
        assertEquals("left_front_leg_flesh", parser.resolvePartId("破甲后用什么打前腿", enemy))
        assertEquals("left_front_leg_plate", parser.resolvePartId("用什么破前腿外甲", enemy))
        assertEquals(RecommendationGoal.STRIP_ARMOR, parser.detectGoal("用什么破甲"))
    }

    @Test
    fun reversesStratagemFromArrowSequence() {
        val parser = WikiQuestionParser(sampleIndex())
        val parsed = parser.parse("↑→↓→ 是什么")

        assertEquals(WikiQuestionIntent.DIRECTIONS, parsed.intent)
        assertEquals(
            listOf("hd2.stratagem.eagle_airstrike"),
            parsed.directionMatches.map { it.entryId },
        )
    }

    @Test
    fun fuzzyRecalls500kgAndDetectsCatalogList() {
        val parser = WikiQuestionParser(sampleIndex())

        val bomb500 = parser.parse("500的按键是什么")
        assertEquals(WikiQuestionIntent.DIRECTIONS, bomb500.intent)
        assertEquals("500", bomb500.coreQuery)
        assertEquals("hd2.stratagem.eagle_500kg_bomb", bomb500.fuzzyMatches.first().item.entryId)

        val catalog = parser.parse("有哪些飞鹰战备")
        assertEquals(WikiQuestionIntent.CATALOG_LIST, catalog.intent)
        assertEquals(StratagemCategory.EAGLE, catalog.catalogFilter?.stratagemCategory)
    }
}
