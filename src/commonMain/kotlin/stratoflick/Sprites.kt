package stratoflick

/** Original sprites, drawn as text. */
object Sprites {
    private val L = mapOf(
        'W' to Pal.CLOUD, 'M' to Pal.MIST, 'S' to Pal.SLATE, 'C' to Pal.CYAN, 'B' to Pal.AZURE,
        'G' to Pal.GOLD, 'A' to Pal.AMBER, 'K' to Pal.SHADOW, 'R' to Pal.EMBER, 'r' to Pal.CRIMSON,
        'P' to Pal.ROSE, 'Y' to Pal.WINDOW, 'D' to Pal.STEEL, 'T' to Pal.TEAL, 'O' to Pal.ORCHID,
    )

    /** The Lark: the little glider that climbs as you score. */
    val LARK = Sprite.of(
        L,
        ".....K.....",
        "....KWK....",
        "...KWCWK...",
        "...KWCWK...",
        "..KWWCWWK..",
        ".KWWWWWWWK.",
        "KWWMWWWMWWK",
        "KWMKKWKKMWK",
        "KMK.KWK.KMK",
        ".K..KSK..K.",
        ".....K.....",
    )

    /** Gold bolt: the REFLEX go-signal. */
    val BOLT = Sprite.of(
        L,
        "....KKKK.",
        "...KGGGK.",
        "..KGGGK..",
        ".KGGGK...",
        "KGGGGGGK.",
        "KKKGGGGK.",
        "..KGGGK..",
        ".KGGGK...",
        ".KGGK....",
        "KGGK.....",
        "KGK......",
        "KK.......",
    )

    /** Red storm: the REFLEX no-go signal (shape differs from the bolt, so it reads without color too). */
    val STORM = Sprite.of(
        L,
        "....KKKK.....",
        "..KKrRRrKKK..",
        ".KrRRRRRRRrK.",
        "KrRRWRRRWRRrK",
        "KRRRRWRWRRRRK",
        "KRRRRRWRRRRRK",
        "KrRRRWRWRRRrK",
        ".KrRWRRRWRrK.",
        "..KKKKKKKKK..",
        "...K..K..K...",
        "..K..K..K....",
    )

    val BALLOON = Sprite.of(
        L,
        "..KKK..",
        ".KWWWK.",
        "KWWWMWK",
        "KWWWMWK",
        ".KWMMK.",
        "..KMK..",
        "...K...",
        "...K...",
        "..KSK..",
        "..KDK..",
    )

    val SATELLITE = Sprite.of(
        L,
        "KKK.....KKK",
        "KBK..K..KBK",
        "KBKKKMKKKBK",
        "KBK.KMK.KBK",
        "KBK..K..KBK",
        "KKK.....KKK",
    )

    val CROSS_ICON = Sprite.of(
        L,
        "...W...",
        "...W...",
        ".......",
        "WW.W.WW",
        ".......",
        "...W...",
        "...W...",
    )

    val TROPHY = Sprite.of(
        L,
        "KKKKKKKKK",
        "KGGGGGGGK",
        "GKGGGGGKG",
        "GKGGGAGKG",
        ".KGGGAGK.",
        "..KGGAK..",
        "...KGK...",
        "...KAK...",
        "..KGGGK..",
        "..KKKKK..",
    )
}
