package io.github.nyaw216.autotranslate.baca

/**
 * Tiruan bunyi yang paling sering muncul di manga. Penerjemah mesin mengejanya atau mengarang artinya,
 * jadi dijawab dari sini. Kuncinya bentuk hiragana satu kali ucap; lihat [onomatope].
 */
private val KAMUS = """
    くる=putar-putar; ぐる=muter-muter; から=krek krek; ころ=gelinding; ごろ=gluduk; ぱち=prok prok; ぱちん=ctak; ぱん=PLAK
    どき=deg-degan; どきん=DEG; どくん=DEG; わく=girang; ざわ=kasak-kusuk; ご=GRRR; ど=DRAP DRAP; どん=DUM; どかん=DUAR!
    ばん=BRAK!; ばたん=BRAK; ばた=gedebuk; どた=gedebak; どさ=BRUK; ばし=BUK!; ばき=KRAK; ぼき=KRAK; がしゃん=PRANG; ぱりん=PRANG
    がた=gredek; がちゃ=ceklek; かち=klik; かた=klotak; こん=tok tok; とん=tuk; ぽん=puk; ぎい=kriet; きい=ciit
    ぴんぽん=ting tong; ちりん=kring; ぴ=bip; ぴかっ=cling; ぴか=cling; きら=kelap-kelip; にこ=senyum; にや=nyengir; にやり=nyengir
    しん=hening…; じ=tatap…; じろ=lirik; ぐう=kruyuk; ぎゅ=erat; ぎゅう=erat; ぐい=tarik; ふわ=empuk; ふら=sempoyongan
    てく=tap tap; すた=tap tap; とぼ=lunglai; ぴょん=lompat; うろ=mondar-mandir; きょろ=celingukan; そわ=gelisah; もじ=malu-malu
    ぶる=gemetar; がくがく=gemetar; がくっ=lemas; ぞく=merinding; ぞわ=merinding; びく=kaget; ぎく=DEG!; がーん=syok!; しゅん=lesu
    いら=kesal; むか=sebel; うと=ngantuk; すや=zzz; ぽろ=tes tes; ぽた=tetes; ざあ=BYUR; しと=rintik; ぱら=rintik
    ひゅう=wuus; びゅう=WUUS; しゅ=syuut; さら=srr; ゆら=goyang; ひら=melayang; ばさ=kibas; ざく=kres; じゅう=cess; ぐつ=blubuk
    ごく=glek; ごくり=glek; もぐ=nyam nyam; ぱく=hap; ぺろ=jilat; ちゅ=cup; はぁ=haah…; はあ=haah…; ぐぅ=kruyuk; ふう=fiuh; ほ=lega
    は=haha; ふ=hehe; へ=hehe; えへ=ehehe; ひそ=bisik-bisik; こそ=diam-diam; わい=ramai; がや=riuh; きゃ=kyaa!
    にゃ=meong; わん=guk guk; ぷん=hmph!; ぷい=hmph; ぷる=kenyal; ずき=cenut-cenut; じん=nyut; がば=HUP; ばち=plak plak; こちょ=kitik-kitik; くす=cekikik
""".trimIndent().split('\n', ';').associate { it.trim().substringBefore('=').let(::kunci) to it.substringAfter('=') }

/** Tulisan pendek di roda undian dan kertas ramalan: tanpa kalimat di sekitarnya, penerjemah mesin salah menebak. */
private val PAPAN = mapOf(
    "大吉" to "hoki besar", "中吉" to "hoki sedang", "小吉" to "hoki kecil", "吉" to "hoki", "凶" to "sial", "大凶" to "sial besar",
    "ハズレ" to "zonk", "はずれ" to "zonk", "当たり" to "menang!", "あたり" to "menang!", "もう一回" to "sekali lagi",
)

fun papan(teks: String): String? = PAPAN[teks.filter { it.isLetter() }]

private const val KECIL = "ぁぃぅぇぉ"

/** Hiragana saja: katakana disamakan, sedang ー っ dan tanda baca dibuang. */
private fun kunci(s: String) = buildString {
    for (c in s) {
        val h = if (c in 'ァ'..'ヶ') c - 0x60 else c
        if (h in 'ぁ'..'ゖ' && h != 'っ') append(h)
    }
}

/** "どどど" menjadi "ど", "くるくる" menjadi "くる". */
private fun satuUcap(k: String): String =
    (1..k.length / 2).firstOrNull { n -> k.length % n == 0 && k == k.take(n).repeat(k.length / n) }?.let(k::take) ?: k

/** Arti [teks] bila ia tiruan bunyi yang dikenal, selain itu null. */
fun onomatope(teks: String): String? {
    // Satu huruf terlalu sering hasil salah baca.
    if (teks.count { it in 'ぁ'..'ヺ' || it == 'ー' } < 2 || teks.any { it.isLetter() && it !in '\u3040'..'\u30ff' }) return null
    val utuh = kunci(teks)
    val pendek = utuh.filterNot { it in KECIL }
    return listOf(utuh, satuUcap(utuh), pendek, satuUcap(pendek)).firstNotNullOfOrNull(KAMUS::get)
        ?: if (utuh.endsWith('つ')) onomatope(utuh.dropLast(1) + 'っ') else null // っ yang terbaca つ
}

/** Bunyi yang tidak ada di kamus: polanya berulang atau dipotong mendadak. */
internal fun miripBunyi(teks: String): Boolean {
    val k = kunci(teks)
    return satuUcap(k) != k || teks.trimEnd('!', '?', '！', '？', '…', '．', '.').lastOrNull() in listOf('っ', 'ッ', 'ー', '〜')
}
