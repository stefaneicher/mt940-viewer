package dev.mt940viewer.model

/** Human-readable descriptions and SWIFT formats of the MT940 fields. */
object Tags {
    data class Info(val name: String, val format: String, val description: String)

    private val INFO = mapOf(
        "20" to Info("Auftragsreferenz", "16x", "Referenz des Absenders für diesen Auszug."),
        "21" to Info("Bezugsreferenz", "16x", "Referenz auf eine zugehörige Nachricht (optional)."),
        "25" to Info("Kontobezeichnung", "35x", "Konto, auf das sich der Auszug bezieht – meist IBAN oder BLZ/Kontonummer."),
        "28" to Info("Auszugsnummer", "5n[/2n]", "Laufende Auszugsnummer."),
        "28C" to Info("Auszugs-/Blattnummer", "5n[/5n]", "Laufende Auszugsnummer und Blattnummer."),
        "60F" to Info("Anfangssaldo", "1!a6!n3!a15d", "Gebuchter Saldo zu Beginn des Auszugs: D/C, Datum JJMMTT, Währung, Betrag."),
        "60M" to Info("Zwischensaldo (Anfang)", "1!a6!n3!a15d", "Anfangssaldo eines Folgeblatts."),
        "61" to Info(
            "Umsatzzeile",
            "6!n[4!n]2a[1!a]15d1!a3!c16x[//16x]",
            "Eine Buchung: Valuta, Buchungsdatum, Soll/Haben, Betrag, Buchungsschlüssel, Referenzen.",
        ),
        "86" to Info("Mehrzweckfeld", "6*65x", "Informationen zur Buchung oder zum Auszug, z. B. Verwendungszweck und Gegenpartei."),
        "62F" to Info("Schlusssaldo", "1!a6!n3!a15d", "Gebuchter Saldo am Ende des Auszugs."),
        "62M" to Info("Zwischensaldo (Ende)", "1!a6!n3!a15d", "Schlusssaldo eines Blatts, das auf einem Folgeblatt weitergeht."),
        "64" to Info("Verfügbarer Saldo", "1!a6!n3!a15d", "Für den Kunden verfügbarer Saldo."),
        "65" to Info("Künftig verfügbarer Saldo", "1!a6!n3!a15d", "Valutarisch künftig verfügbarer Saldo."),
    )

    fun info(tag: String): Info? = INFO[tag]
}
