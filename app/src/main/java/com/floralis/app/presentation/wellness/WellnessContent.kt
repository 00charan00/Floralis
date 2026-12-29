package com.floralis.app.presentation.wellness

/** Bundled, offline, general information only: no medication names, doses or individual advice. */
data class WellnessSection(val title: String, val points: List<String> = emptyList())

object WellnessContent {
    val sections = listOf(
        WellnessSection(
            "Pregnancy and periods",
            listOf(
                "Pregnancy is less likely during a period, but still possible.",
                "Ovulation can come earlier than expected.",
                "Sperm can survive up to about 5 days.",
            ),
        ),
        WellnessSection(
            "Condoms",
            listOf(
                "Prevent pregnancy and reduce the risk of many STIs.",
                "Use a new one every time, from start to finish.",
                "Check the expiry date. Avoid oil-based products with latex.",
            ),
        ),
        WellnessSection(
            "Contraception",
            listOf(
                "Many options exist: condoms, hormonal methods, IUDs, implants.",
                "A doctor, nurse or pharmacist can help you choose.",
                "After unprotected sex or a broken condom, ask a pharmacist about emergency contraception soon.",
            ),
        ),
        WellnessSection(
            "STIs",
            listOf(
                "Calendar methods don't protect against STIs.",
                "Many STIs have no symptoms. Get tested if you may be exposed.",
            ),
        ),
        WellnessSection(
            "Consent",
            listOf(
                "Always voluntary. Either person can change their mind at any time.",
            ),
        ),
    )

    val references = listOf(
        "CDC: Standard Days Method.",
        "WHO: Family Planning handbook (Calendar Rhythm).",
        "WHO: adult BMI classification; WHO expert consultation on BMI in Asian populations (Lancet 2004).",
        "CDC and WHO guidance on condoms and STI prevention.",
    )
}
