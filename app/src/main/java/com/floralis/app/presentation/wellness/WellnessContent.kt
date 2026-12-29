package com.floralis.app.presentation.wellness

/**
 * Bundled, offline educational text. General information only: it gives no medication names, doses or individual
 * recommendations and calculates no pregnancy risk.
 */
data class WellnessSection(val title: String, val intro: String? = null, val points: List<String> = emptyList())
data class WellnessFaq(val question: String, val answer: String)

object WellnessContent {
    const val PERIOD_PREGNANCY =
        "Pregnancy is less likely during menstruation, but it is still possible. Ovulation can happen earlier than expected, " +
            "especially with shorter or variable cycles. Sperm can survive for several days, so sex during a period can sometimes " +
            "result in pregnancy."

    val sections = listOf(
        WellnessSection(
            "Pregnancy and your period",
            PERIOD_PREGNANCY,
            listOf(
                "Menstruation is not contraception.",
                "The last day of bleeding is not guaranteed to be safe.",
                "Sex immediately after a period is not guaranteed to be safe.",
                "Calendar predictions cannot confirm that ovulation has not already happened.",
            ),
        ),
        WellnessSection(
            "How pregnancy happens",
            "Ovulation is the release of an egg. The egg can be fertilised for roughly 12 to 24 hours. Sperm can survive for up to about five days in favourable conditions, so pregnancy can result from sex several days before ovulation. Ovulation timing varies between people and between cycles, and it is not always on day 14.",
        ),
        WellnessSection(
            "Condoms",
            "Condoms help prevent pregnancy and reduce the risk of many sexually transmitted infections (STIs).",
            listOf(
                "Use a new condom for every act of vaginal or anal sex.",
                "Use it correctly from start to finish.",
                "Check the expiry date and that the packaging is intact.",
                "Use water-based or silicone-based lubricant with latex condoms.",
                "Oil-based products can weaken latex and cause a condom to break.",
            ),
        ),
        WellnessSection(
            "Other contraception",
            "There are many medically recognised options, including condoms, hormonal contraception, intrauterine devices (IUDs) and implants. They differ in how well they work, how they are used, side effects and who they suit. Floralis can't recommend a method for you: a doctor, nurse or pharmacist can talk through the options and what is available where you live.",
        ),
        WellnessSection(
            "Emergency contraception",
            "Emergency contraception may be appropriate after unprotected sex or when contraception has failed, for example a condom that broke or slipped.",
            listOf(
                "Different methods have different time limits, and acting sooner is generally better.",
                "It does not protect against STIs.",
                "A pharmacist or healthcare professional can explain the options available to you and which suit your situation.",
            ),
        ),
        WellnessSection(
            "Preventing STIs",
            "Preventing pregnancy and preventing STIs are different goals.",
            listOf(
                "Calendar methods and fertility estimates do not protect against STIs.",
                "Condoms reduce the risk of many STIs, though not all of them.",
                "Testing matters if you may have been exposed. Many infections cause no noticeable symptoms.",
                "A clinic, doctor or pharmacist can advise on testing and treatment.",
            ),
        ),
        WellnessSection(
            "Consent",
            "Sexual activity must always be voluntary.",
            listOf(
                "Both partners must agree.",
                "Either partner can change their mind at any time.",
                "Consent must never be obtained through force, pressure or manipulation.",
            ),
        ),
    )

    val faqs = listOf(
        WellnessFaq(
            "Can someone get pregnant during their period?",
            "Yes. It is less likely than at other times, but it is possible. Ovulation can come earlier than expected, especially with a shorter or variable cycle, and sperm can survive for several days.",
        ),
        WellnessFaq(
            "Is the last day of a period safe?",
            "No day can be guaranteed safe without contraception. In a shorter cycle the fertile window can begin soon after bleeding stops, and sperm from sex on the last days of a period may still be present when ovulation happens.",
        ),
        WellnessFaq(
            "Can someone get pregnant immediately after a period?",
            "Yes. The days right after a period are not guaranteed to be safe, particularly with short or irregular cycles.",
        ),
        WellnessFaq(
            "Does a regular 28-day cycle guarantee ovulation on day 14?",
            "No. Ovulation timing varies even in people with regular cycles, and things like illness, stress or travel can shift it. The \"day 14\" idea is only an average.",
        ),
        WellnessFaq(
            "Can sperm survive until ovulation?",
            "They can. Sperm can live for up to about five days in favourable conditions, which is why sex in the days before ovulation can lead to pregnancy.",
        ),
        WellnessFaq(
            "Do calendar apps prevent pregnancy?",
            "No. An app can only estimate from your past cycles and cannot tell whether you have ovulated. Even when used exactly as directed, calendar-based methods are less effective than most other methods, and less effective still when used imperfectly. Floralis is not a contraceptive or a medical device.",
        ),
        WellnessFaq(
            "Do condoms protect against STIs?",
            "They reduce the risk of many STIs when used correctly every time, but they don't remove it completely, because some infections can spread through skin that a condom doesn't cover.",
        ),
        WellnessFaq(
            "What should someone do if a condom breaks?",
            "Don't panic, but act quickly. Emergency contraception may be an option and works best the sooner it is used, so speak to a pharmacist or healthcare professional promptly about what is available to you. Consider an STI check, and take a pregnancy test if your period is late.",
        ),
        WellnessFaq(
            "When should someone consider pregnancy testing?",
            "If your period is late or missed, or you have other reasons to think you could be pregnant. Follow the instructions that come with the test, as they say when it is reliable. If the timing is uncertain, the result is unclear, or you have a missed period and a negative test, speak to a healthcare professional. Floralis cannot tell you whether you are pregnant.",
        ),
    )

    val references = listOf(
        "CDC: Contraception, fertility awareness-based methods (Standard Days Method).",
        "WHO and Johns Hopkins CCP: Family Planning, a Global Handbook for Providers (Calendar Rhythm Method).",
        "WHO: Obesity, preventing and managing the global epidemic (2000), adult BMI classification.",
        "WHO expert consultation, Lancet 2004;363:157-163: Appropriate body-mass index for Asian populations.",
        "CDC and WHO guidance on condom use and STI prevention.",
    )
}
