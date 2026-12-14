package at.noodlefun.checklist.data

data class FormDef(
    val id: String,
    val de: String,
    val zh: String,
    val frequencyDe: String,
)

data class PestPoint(
    val id: String,
    val position: String,
    val device: String,
    val target: String,
)

object Forms {
    const val KUEHL = "kuehl"
    const val WARE = "wareneingang"
    const val REINIGUNG = "reinigung"
    const val GETRAENKE = "getraenke"
    const val SCHAEDLINGE = "schaedlinge"
    const val MASSNAHME = "massnahme"
    const val NOTLICHT = "notlicht"
    const val NOTLICHT_JAHR = "notlicht_jahr"

    val kuehl = FormDef(KUEHL, "Kühltemperaturkontrolle", "冷藏温度检查", "täglich")
    val ware = FormDef(WARE, "Wareneingangskontrolle", "进货验收检查", "bei jeder Lieferung")
    val reinigung = FormDef(REINIGUNG, "Reinigungs- und Desinfektionsplan", "清洁与消毒计划", "täglich / wöchentlich / monatlich")
    val getraenke = FormDef(GETRAENKE, "Getränke-Tagesprotokoll", "饮料每日记录", "täglich, Inventur monatlich")
    val schaedlinge = FormDef(SCHAEDLINGE, "Schädlingsmonitoring – Kontrollblatt", "虫害监测 – 检查表", "monatlich")
    val massnahme = FormDef(MASSNAHME, "Schädlingsmonitoring – Maßnahmenblatt", "虫害监测 – 措施表", "bei Auffälligkeit")

    val notlicht = FormDef(NOTLICHT, "Sicherheitsbeleuchtung – Monatliche Funktionsprüfung", "出口标志灯 – 每月功能检查", "monatlich")
    val notlichtJahr = FormDef(NOTLICHT_JAHR, "Sicherheitsbeleuchtung – Jährliche Batterie-Kapazitätsprüfung", "出口标志灯 – 每年电池容量检查", "jährlich")

    /** Alle Formulare (fuer Verlauf und PDF). */
    val all = listOf(kuehl, ware, reinigung, getraenke, schaedlinge, massnahme, notlicht, notlichtJahr)

    fun def(id: String): FormDef = all.first { it.id == id }

    /** Kontrollpunkte laut Schaedlingsmonitoring-Plan (Plan ist massgeblich). */
    val pestPoints = listOf(
        PestPoint("P01", "Eingang / Gastraum", "Ultraschallgerät", "Ratten / Mäuse"),
        PestPoint("P02", "Küche – Eingang", "Klebefalle", "Kakerlaken"),
        PestPoint("P03", "Lager – Lebensmittel", "Klebefalle", "Kakerlaken"),
        PestPoint("P04", "Lager / Umkleide", "Ultraschallgerät", "Ratten / Mäuse"),
        PestPoint("P05", "Übergang Küche", "Pheromonfalle", "Motten"),
        PestPoint("P06", "Gastraum – rechts", "Klebefalle", "Kakerlaken"),
        PestPoint("P07", "WC – Bereich", "Klebefalle", "Silberfische"),
        PestPoint("P08", "Servicebereich", "Klebefalle", "Kakerlaken"),
    )

    fun pest(id: String): PestPoint? = pestPoints.firstOrNull { it.id == id }
}

object ListKeys {
    const val DEVICES = "devices"
    const val DRINKS = "drinks"
    const val CLEANING = "cleaning"
    const val LIGHTS = "lights"
}

/** Ausgangswerte der verwaltbaren Listen (aus den bisherigen Papierformularen). */
object Seeds {

    val devices: List<ManagedItem> = listOf(
        dev("k1", "Kühlschrank 1", "2", "4", "3"),
        dev("k2", "Kühlschrank 2", "2", "4", "3"),
        dev("k3", "Kühlschrank 3", "2", "4", "3"),
        dev("k4", "Kühlschrank 4", "", "4", "3"),
        dev("k5", "Kühlschrank 5", "", "4", "3"),
        dev("k6", "Kühlschrank 6", "", "4", "3"),
        dev("t1", "Tiefkühler 1", "", "-18", "-20"),
        dev("t2", "Tiefkühler 2", "", "-18", "-20"),
    )

    /** default = vorgeschlagene Standardtemperatur (Platzhalter, in den Einstellungen anpassbar). */
    private fun dev(id: String, name: String, min: String, max: String, default: String) =
        ManagedItem(id, name, mapOf("min" to min, "max" to max, "default" to default))

    val drinks: List<ManagedItem> = listOf(
        "Coca-Cola 0.33 L", "Coca-Cola 0.5 L", "Eistee 0.33 L", "Eistee 0.5 L",
        "Fanta 0.33 L", "Red Bull 0.25 L", "Römerquelle still 0.5 L",
        "Römerquelle prickelnd 0.5 L", "Aloe Vera 0.5 L", "Großes Wasser 1.5 L",
        "Wieselburger 0.5 L", "Gösser 0.5 L",
    ).mapIndexed { i, n -> ManagedItem("dr${i + 1}", n) }

    val lights: List<ManagedItem> = listOf(
        ManagedItem("li1", "Ausgangsleuchte 1"),
        ManagedItem("li2", "Ausgangsleuchte 2"),
    )

    private const val LABEL = "laut Produktetikett"
    private const val MANUAL = "laut Herstellerangabe"

    private fun c(
        n: Int, de: String, zh: String, freq: String, how: String, agent: String, contact: String = LABEL,
    ) = ManagedItem(
        "r$n", de,
        mapOf("zh" to zh, "freq" to freq, "how" to how, "agent" to agent, "contact" to contact),
    )

    /** ENTWURF: Methode und Mittelart bitte vom Betrieb bestaetigen; konkrete Produkte eintragen. */
    val cleaning: List<ManagedItem> = listOf(
        c(1, "Reinigung aller Arbeitsflächen", "所有工作台面的清洁", "täglich",
            "Grobschmutz entfernen, mit Reinigerlösung abwischen, mit klarem Wasser nachwischen, trocknen", "Allzweck-/Fettreiniger"),
        c(2, "Desinfektion aller Arbeitsflächen", "所有工作台面的消毒", "wöchentlich",
            "Nach der Reinigung Desinfektionsmittel auftragen, einwirken lassen, mit Trinkwasser abspülen", "Flächendesinfektionsmittel"),
        c(3, "Wände, Türen, Türgriffe, Schränke", "墙壁、门、门把手、柜子", "täglich",
            "Feucht abwischen, Griffe und Kontaktflächen gründlich reinigen", "Allzweckreiniger"),
        c(4, "Maschinen, Geräte Reinigung", "机器、设备清洁", "täglich",
            "Gerät ausschalten, Außenflächen und Kontaktteile abwischen, nachwischen", "Allzweck-/Fettreiniger"),
        c(5, "Maschinen, Geräte Desinfektion", "机器、设备消毒", "wöchentlich",
            "Nach der Reinigung desinfizieren, einwirken lassen, mit Trinkwasser abspülen", "Flächendesinfektionsmittel"),
        c(6, "Reinigung Getränkeschankanlage", "饮料分装设备清洁", "täglich",
            "Auslaufteile abnehmen, reinigen, gründlich spülen, trocknen", "Allzweckreiniger (lebensmittelgeeignet)"),
        c(7, "Fritteuse", "油炸锅", "täglich",
            "Gerät abkühlen lassen, Behälter und Außenflächen reinigen, Fettzustand prüfen", "Fettlöser"),
        c(27, "Dunstabzugshaube: Fettabscheideelemente – Kontrolle vor Betriebsbeginn", "排油烟罩油网 – 开店前检查", "täglich",
            "Vor Betriebsbeginn prüfen: Filter sauber, unbeschädigt und richtig eingesetzt; bei Bedarf reinigen (Bescheid Auflage 31)", "Fettlöser (nur bei Bedarf)"),
        c(28, "Dunstabzugshaube: Fettabscheideelemente – Reinigung (mindestens wöchentlich)", "排油烟罩油网 – 清洁（至少每周一次）", "wöchentlich",
            "Filter ausbauen, entfetten, gründlich spülen, trocknen und wieder einsetzen; Zeitpunkt und Name werden hier dokumentiert (Bescheid Auflage 31)", "Fettlöser"),
        c(8, "Konvektomat, Backofen (Verkrustungen)", "万能蒸烤箱、烤箱去垢", "wöchentlich",
            "Reinigungsprogramm bzw. Ofenreiniger verwenden, gründlich ausspülen", "Ofen-/Konvektomatreiniger", MANUAL),
        c(9, "Edelstahlpflege", "不锈钢保养", "wöchentlich",
            "Oberflächen sauber wischen, in Schliffrichtung pflegen und trocknen", "Edelstahlpflegemittel"),
        c(10, "Glasflächen / Spiegel", "玻璃表面 / 镜子", "wöchentlich",
            "Mit Glasreiniger besprühen, mit fusselfreiem Tuch abziehen", "Glasreiniger"),
        c(11, "Gastraum", "用餐区", "täglich",
            "Tische, Stühle und Theke abwischen, Boden reinigen", "Allzweckreiniger"),
        c(12, "Fußbodenreinigung", "地面清洁", "täglich",
            "Kehren, feucht wischen", "Bodenreiniger"),
        c(13, "Fußboden Desinfektion", "地面消毒", "wöchentlich",
            "Nach der Reinigung mit Desinfektionsmittel wischen, einwirken lassen", "Flächendesinfektionsmittel"),
        c(14, "Toilettenreinigung", "卫生间清洁", "täglich",
            "WC, Waschbecken, Armaturen und Griffe reinigen/desinfizieren, Boden wischen", "Sanitärreiniger / Desinfektionsreiniger"),
        c(15, "Reinigung Kühlschrank/-haus", "冰箱 / 冷藏库清洁", "wöchentlich",
            "Ware ausräumen, Innenflächen und Fächer reinigen, nachwischen, trocknen", "Allzweckreiniger (lebensmittelgeeignet)"),
        c(16, "Tiefkühlschrank/-haus Reinigung", "冷冻柜 / 冷冻库清洁", "wöchentlich",
            "Wie Kühlschrank; bei Bedarf abtauen", "Allzweckreiniger (lebensmittelgeeignet)"),
        c(17, "Hinter- und Unterseite des Tiefkühlschranks", "冷冻柜后面及下面", "wöchentlich",
            "Staub und Schmutz entfernen, feucht wischen", "Allzweckreiniger"),
        c(18, "Dichtungen der Kühlschubladen", "冷藏抽屉密封条", "täglich",
            "Dichtungen abwischen, auf Schäden prüfen", "Allzweckreiniger"),
        c(19, "Bereiche hinter und unter Kühlgeräten", "制冷设备后面及下面", "monatlich / bei Bedarf",
            "Zugang schaffen, Staub entfernen, feucht wischen", "Allzweckreiniger"),
        c(20, "Geschirrspülmaschine (Reiniger)", "洗碗机（清洁剂）", "", "Dosierung/Nachfüllen laut Gerätehandbuch", "Maschinenreiniger", MANUAL),
        c(21, "Geschirrspülmaschine (Klarspüler)", "洗碗机（漂洗剂）", "", "Dosierung/Nachfüllen laut Gerätehandbuch", "Klarspüler", MANUAL),
        c(22, "Geschirrspülmaschine (Entkalker)", "洗碗机（除垢剂）", "", "Entkalkung laut Gerätehandbuch", "Entkalker", MANUAL),
        c(23, "Gläserspülmaschine (Reiniger)", "洗杯机（清洁剂）", "", "Dosierung/Nachfüllen laut Gerätehandbuch", "Maschinenreiniger", MANUAL),
        c(24, "Gläserspülmaschine (Entkalker)", "洗杯机（除垢剂）", "", "Entkalkung laut Gerätehandbuch", "Entkalker", MANUAL),
        c(25, "Eismaschine", "制冰机", "", "Reinigung und Desinfektion laut Gerätehandbuch", "Reiniger/Desinfektion laut Hersteller", MANUAL),
        c(26, "Kaffeemaschine", "咖啡机", "", "Reinigungsprogramm laut Gerätehandbuch", "Kaffeemaschinenreiniger", MANUAL),
    )
}
