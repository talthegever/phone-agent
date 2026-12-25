package com.phoneagent.app.resolver

import org.junit.Assert.assertEquals
import org.junit.Test

class HebrewSoundTest {
    @Test
    fun namesAsSpeechRecognitionWritesThem() {
        val names = mapOf(
            "אבא" to "Abba Aba abah", "אמא" to "Emma Ema Ima eema", "אימא" to "Emma Ima",
            "סבתא" to "Savta", "סבא" to "Saba Sabba", "דנה" to "Dana Danna", "דן" to "Dan",
            "נועה" to "Noa Noah", "משה" to "Moshe", "יוסי" to "Yossi Yosi", "יוסף" to "Yosef",
            "שלמה" to "Shlomo", "מרים" to "Miriam", "רחל" to "Rachel", "שרה" to "Sarah Sara",
            "יהונתן" to "Yehonatan", "יונתן" to "Yonatan Jonathan", "אביגיל" to "Avigail",
            "נחמה" to "Nechama", "בנימין" to "Binyamin", "מיכאל" to "Michael", "דוד" to "David",
            "איתי" to "Itai Itay", "איתן" to "Eitan Eytan", "חיים" to "Chaim Haim", "צבי" to "Tzvi Zvi",
            "אייל" to "Eyal", "עידו" to "Ido", "עומר" to "Omer", "גיא" to "Guy", "ליאור" to "Lior",
            "נועם" to "Noam", "יעל" to "Yael", "שי" to "Shai Shay", "תמר" to "Tamar", "רות" to "Ruth",
            "רועי" to "Roee Roi", "הילה" to "Hila", "קרן" to "Keren", "אורי" to "Uri Ori", "כהן" to "Cohen",
            "לוי" to "Levi Levy", "מזרחי" to "Mizrahi", "פרץ" to "Peretz Perez", "פרידמן" to "Friedman",
            "גולן" to "Golan", "ג'ולי" to "Julie", "שוורץ" to "Schwartz", "אבי" to "Avi", "גל" to "Gal",
            "עדי" to "Adi", "ענת" to "Anat", "טל" to "Tal", "חנה" to "Hannah Hana", "יעקב" to "Yaakov",
            "אלישבע" to "Elisheva", "ניר" to "Nir Neer", "שירה" to "Shira", "אפרת" to "Efrat",
        )
        val missed = names.flatMap { (hebrew, spoken) ->
            spoken.split(" ").filter { HebrewSound.distance(it, hebrew) == null }.map { "$it -> $hebrew" }
        }
        assertEquals(emptyList<String>(), missed)
    }

    @Test
    fun otherNamesAreNotTheSameSound() {
        val wrong = listOf(
            "Abba" to "אבי", "Emma" to "אמיר", "Emma" to "עמי", "Dana" to "דן",
            "Dan" to "דנה", "Dana" to "דינה", "Dan" to "דני", "Noa" to "נוי", "Avi" to "אבא",
            "Gal" to "גלית", "Tal" to "טליה", "Yossi" to "יוסף", "Ron" to "רונית", "Uri" to "אוריה",
            "Sarah" to "שיר", "Omer" to "עמרי", "Golan" to "גילה", "Emma" to "מוסך",
        ).filter { (latin, hebrew) -> HebrewSound.distance(latin, hebrew) != null }
        assertEquals(emptyList<Pair<String, String>>(), wrong)
    }
}
