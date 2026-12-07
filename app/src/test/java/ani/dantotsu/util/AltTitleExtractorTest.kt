package ani.dantotsu.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** Description shapes taken from the Keiyoushi and Aniyomi extension sources. */
class AltTitleExtractorTest {

    private fun assertTitles(description: String, vararg expected: String) =
        assertEquals(expected.toList(), AltTitleExtractor.extract(description))

    @Test
    fun markdownBuilderList() = assertTitles(
        "A story.\n\n**Alternative Names:**\n- Oshi no Ko\n- \\[Oshi no Ko\\]\n- 推しの子\n\n**Links:**\n- [AniList](https://anilist.co/manga/1)",
        "Oshi no Ko", "[Oshi no Ko]", "推しの子",
    )

    @Test
    fun markdownBuilderLocalisedLabel() = assertTitles(
        "Synopsis\n\n**Títulos alternativos:**\n- Uno\n- Dos",
        "Uno", "Dos",
    )

    @Test
    fun markdownFieldRun() = assertTitles(
        "**Tên khác:** Tên A, Tên B · **Tác giả:** Someone",
        "Tên A", "Tên B",
    )

    @Test
    fun fieldLabelWithColon() = assertTitles("**Other names::** One; Two", "One", "Two")

    @Test
    fun plainInline() = assertTitles(
        "Long synopsis here.\n\nAlternative Name: Solo Leveling, Na Honjaman Level-up",
        "Solo Leveling", "Na Honjaman Level-up",
    )

    @Test
    fun headingThenPlainLines() = assertTitles(
        "Альтернативные названия:\nПоднятие уровня / Solo Leveling\n\nОписание.",
        "Поднятие уровня", "Solo Leveling",
    )

    @Test
    fun themesiaPrefixWithBullets() = assertTitles(
        "Synopsis\n\nNom alternatif : \n- Un\n- Deux",
        "Un", "Deux",
    )

    @Test
    fun arabicAndPlural() {
        assertTitles("أسماء أخرى:\nاسم واحد", "اسم واحد")
        assertTitles("Associated Name(s):\n- One\n- Two", "One", "Two")
        assertTitles("\n\nAlt name(s): One | Two", "One", "Two")
    }

    @Test
    fun cjkLabels() {
        assertTitles("別名: 名前、別の名前", "名前", "別の名前")
        assertTitles("**다른 제목:**\n- 제목", "제목")
    }

    @Test
    fun keepsTitlesWithSlashes() = assertTitles("Synonyms: Fate/Zero", "Fate/Zero")

    @Test
    fun ignoresPlaceholdersAndProse() {
        assertTitles("Alternative: Updating")
        assertTitles("An alternative history where names: are odd.")
        assertTitles("Tên khác: Ab\nThe synopsis follows on the next line.", "Ab")
    }

    @Test
    fun keepsSentenceLongNovelTitles() {
        val long = "Мама-искательница приключений, которая пробудила навыки \\[домохозяйки\\] с помощью " +
            "бонуса за вход, извлекает максимальную пользу из своей жизни искателя приключений с помощью " +
            "еженедельных листовок, которые она получает!"
        assertEquals(1, AltTitleExtractor.extract("**Alternative titles:**\n- $long").size)
    }
}
