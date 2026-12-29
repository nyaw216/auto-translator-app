package io.github.nyaw216.autotranslate.baca

import io.github.nyaw216.autotranslate.Tujuan

/**
 * Tiruan bunyi yang paling sering muncul di manga. Penerjemah mesin mengejanya atau mengarang artinya,
 * jadi dijawab dari sini. Kuncinya bentuk hiragana satu kali ucap, isinya arti Indonesia/Inggris; lihat [onomatope].
 */
private val KAMUS = """
    くる=putar-putar/spin; ぐる=muter-muter/whirl; から=krek krek/clatter; ころ=gelinding/roll; ごろ=gluduk/rumble; ぱち=prok prok/clap clap
    ぱちん=ctak/snap; ぱん=PLAK/SLAP; どき=deg-degan/ba-dump; どきん=DEG/BA-DUMP; どくん=DEG/THUMP; わく=girang/excited; ざわ=kasak-kusuk/murmur
    ご=GRRR/RUMBLE; ど=DRAP DRAP/DASH; どん=DUM/BOOM; どかん=DUAR!/KABOOM!; ばん=BRAK!/BAM!; ばたん=BRAK/SLAM; ばた=gedebuk/patter
    どた=gedebak/stomp; どさ=BRUK/THUD; ばし=BUK!/SMACK!; ばき=KRAK/CRACK; ぼき=KRAK/SNAP; がしゃん=PRANG/CRASH; ぱりん=PRANG/SHATTER
    がた=gredek/rattle; がちゃ=ceklek/click; かち=klik/click; かた=klotak/clack; こん=tok tok/knock knock; とん=tuk/tap; ぽん=puk/pat
    ぎい=kriet/creak; きい=ciit/screech; ぴんぽん=ting tong/ding dong; ちりん=kring/ring; ぴ=bip/beep; ぴかっ=cling/flash; ぴか=cling/sparkle
    きら=kelap-kelip/twinkle; にこ=senyum/smile; にや=nyengir/smirk; にやり=nyengir/smirk; しん=hening…/silence…; じ=tatap…/stare…
    じろ=lirik/glance; ぐう=kruyuk/growl; ぎゅ=erat/squeeze; ぎゅう=erat/squeeze; ぐい=tarik/tug; ふわ=empuk/fluffy; ふら=sempoyongan/wobble
    てく=tap tap/tap tap; すた=tap tap/tap tap; とぼ=lunglai/trudge; ぴょん=lompat/hop; うろ=mondar-mandir/wander
    きょろ=celingukan/look around; そわ=gelisah/fidget; もじ=malu-malu/fidget; ぶる=gemetar/shiver; がくがく=gemetar/tremble; がくっ=lemas/slump
    ぞく=merinding/shudder; ぞわ=merinding/chills; びく=kaget/flinch; ぎく=DEG!/GULP!; がーん=syok!/shock!; しゅん=lesu/droop; いら=kesal/irked
    むか=sebel/grr; うと=ngantuk/drowsy; すや=zzz/zzz; ぽろ=tes tes/drip drip; ぽた=tetes/drip; ざあ=BYUR/POUR; しと=rintik/drizzle
    ぱら=rintik/patter; ひゅう=wuus/whoosh; びゅう=WUUS/WHOOSH; しゅ=syuut/swish; さら=srr/rustle; ゆら=goyang/sway; ひら=melayang/flutter
    ばさ=kibas/flap; ざく=kres/crunch; じゅう=cess/sizzle; ぐつ=blubuk/bubble; ごく=glek/gulp; ごくり=glek/gulp; もぐ=nyam nyam/munch munch
    ぱく=hap/chomp; ぺろ=jilat/lick; ちゅ=cup/smooch; はぁ=haah…/haah…; はあ=haah…/haah…; ぐぅ=kruyuk/growl; ふう=fiuh/phew; ほ=lega/phew
    は=haha/haha; ふ=hehe/hehe; へ=hehe/hehe; えへ=ehehe/ehehe; ひそ=bisik-bisik/whisper; こそ=diam-diam/sneak; わい=ramai/chatter
    がや=riuh/clamor; きゃ=kyaa!/kyaa!; にゃ=meong/meow; わん=guk guk/woof woof; ぷん=hmph!/hmph!; ぷい=hmph/hmph; ぷる=kenyal/jiggle
    ずき=cenut-cenut/throb; じん=nyut/tingle; がば=HUP/LEAP; ばち=plak plak/crackle; こちょ=kitik-kitik/tickle tickle; くす=cekikik/giggle
""".trimIndent().split('\n', ';').associate { it.trim().substringBefore('=').let(::kunci) to it.substringAfter('=') }

/** Tulisan pendek di roda undian dan kertas ramalan: tanpa kalimat di sekitarnya, penerjemah mesin salah menebak. */
private val PAPAN = mapOf(
    "大吉" to "hoki besar/great luck", "中吉" to "hoki sedang/good luck", "小吉" to "hoki kecil/small luck", "吉" to "hoki/luck",
    "凶" to "sial/bad luck", "大凶" to "sial besar/terrible luck", "ハズレ" to "zonk/miss", "はずれ" to "zonk/miss",
    "当たり" to "menang!/winner!", "あたり" to "menang!/winner!", "もう一回" to "sekali lagi/try again",
)

fun papan(teks: String): String? = PAPAN[teks.filter { it.isLetter() }]

/** Bagian "arti Indonesia/Inggris" untuk bahasa tujuannya. */
fun String.menurut(tujuan: Tujuan) = if (tujuan == Tujuan.INGGRIS) substringAfter('/') else substringBefore('/')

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
