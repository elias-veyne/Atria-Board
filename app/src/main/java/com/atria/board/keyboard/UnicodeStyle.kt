package com.atria.board.keyboard

/**
 * Unicode text styles that change committed text in other apps (the mechanism
 * used by "font keyboards" on Android). An imported .ttf can style the keyboard
 * UI, while one of these alphabets styles the characters sent to the editor.
 */
enum class UnicodeStyle(val label: String, val sample: String) {
    NORMAL("Normal", "Ab"),
    BOLD("Bold", "𝐚"),
    ITALIC("Italic", "𝑎"),
    BOLD_ITALIC("Bold Italic", "𝒂"),
    SCRIPT("Script", "𝒶"),
    BOLD_SCRIPT("Bold Script", "𝓪"),
    FRAKTUR("Fraktur", "𝔞"),
    BOLD_FRAKTUR("Bold Fraktur", "𝖆"),
    DOUBLE_STRUCK("Double-struck", "𝕒"),
    SANS("Sans", "𝖺"),
    SANS_BOLD("Sans Bold", "𝗮"),
    SANS_ITALIC("Sans Italic", "𝘢"),
    SANS_BOLD_ITALIC("Sans Bold Italic", "𝙖"),
    MONOSPACE("Monospace", "𝚊"),
    CIRCLED("Circled", "Ⓐⓑ"),
    SMALL_CAPS("Small caps", "ᴀʙ"),
    FULLWIDTH("Fullwidth", "Ａｂ");

    fun convert(input: String): String = when (this) {
        NORMAL -> input
        else -> buildString(input.length) {
            for (ch in input) append(mapChar(ch))
        }
    }

    private fun mapChar(ch: Char): Char {
        if (ch in 'a'..'z') return fromAlphabet(ch - 'a', LOWER)
        if (ch in 'A'..'Z') return fromAlphabet(ch - 'A', UPPER)
        if (ch in '0'..'9') {
            val table = digitTable() ?: return ch
            return table.getOrElse(ch - '0') { ch }
        }
        return ch
    }

    private fun fromAlphabet(idx: Int, upper: Boolean): Char {
        val table = when (this) {
            BOLD -> if (upper) BOLD_UPPER else BOLD_LOWER
            ITALIC -> if (upper) ITALIC_UPPER else ITALIC_LOWER
            BOLD_ITALIC -> if (upper) BOLD_ITALIC_UPPER else BOLD_ITALIC_LOWER
            SCRIPT -> if (upper) SCRIPT_UPPER else SCRIPT_LOWER
            BOLD_SCRIPT -> if (upper) BOLD_SCRIPT_UPPER else BOLD_SCRIPT_LOWER
            FRAKTUR -> if (upper) FRAKTUR_UPPER else FRAKTUR_LOWER
            BOLD_FRAKTUR -> if (upper) BOLD_FRAKTUR_UPPER else BOLD_FRAKTUR_LOWER
            DOUBLE_STRUCK -> if (upper) DOUBLE_STRUCK_UPPER else DOUBLE_STRUCK_LOWER
            SANS -> if (upper) SANS_UPPER else SANS_LOWER
            SANS_BOLD -> if (upper) SANS_BOLD_UPPER else SANS_BOLD_LOWER
            SANS_ITALIC -> if (upper) SANS_ITALIC_UPPER else SANS_ITALIC_LOWER
            SANS_BOLD_ITALIC -> if (upper) SANS_BOLD_ITALIC_UPPER else SANS_BOLD_ITALIC_LOWER
            MONOSPACE -> if (upper) MONOSPACE_UPPER else MONOSPACE_LOWER
            CIRCLED -> if (upper) CIRCLED_UPPER else CIRCLED_LOWER
            SMALL_CAPS -> SMALL_CAPS_LOWER
            FULLWIDTH -> if (upper) FULLWIDTH_UPPER else FULLWIDTH_LOWER
            NORMAL -> error("unreachable")
        }
        return table.getOrElse(idx) { '?' }
    }

    private fun digitTable(): String? = when (this) {
            BOLD -> BOLD_DIGITS
            DOUBLE_STRUCK -> DOUBLE_STRUCK_DIGITS
            SANS -> SANS_DIGITS
            SANS_BOLD -> SANS_BOLD_DIGITS
            MONOSPACE -> MONOSPACE_DIGITS
            CIRCLED -> CIRCLED_DIGITS
            FULLWIDTH -> FULLWIDTH_DIGITS
        else -> null
    }

    companion object {
        private const val UPPER = true
        private const val LOWER = false

        private const val BOLD_UPPER = "𝐀𝐁𝐂𝐃𝐄𝐅𝐆𝐇𝐈𝐉𝐊𝐋𝐌𝐍𝐎𝐏𝐐𝐑𝐒𝐓𝐔𝐕𝐖𝐗𝐘𝐙"
        private const val BOLD_LOWER = "𝐚𝐛𝐜𝐝𝐞𝐟𝐠𝐡𝐢𝐣𝐤𝐥𝐦𝐧𝐨𝐩𝐪𝐫𝐬𝐭𝐮𝐯𝐰𝐱𝐲𝐳"
        private const val BOLD_DIGITS = "𝟎𝟏𝟐𝟑𝟒𝟓𝟔𝟕𝟖𝟗"
        private const val ITALIC_UPPER = "𝐴𝐵𝐶𝐷𝐸𝐹𝐺𝐻𝐼𝐽𝐾𝐿𝑀𝑁𝑂𝑃𝑄𝑅𝑆𝑇𝑈𝑉𝑊𝑋𝑌𝑍"
        private const val ITALIC_LOWER = "𝑎𝑏𝑐𝑑𝑒𝑓𝑔ℎ𝑖𝑗𝑘𝑙𝑚𝑛𝑜𝑝𝑞𝑟𝑠𝑡𝑢𝑣𝑤𝑥𝑦𝑧"
        private const val BOLD_ITALIC_UPPER = "𝑨𝑩𝑪𝑫𝑬𝑭𝑮𝑯𝑰𝑱𝑲𝑳𝑴𝑵𝑶𝑷𝑸𝑹𝑺𝑻𝑼𝑽𝑾𝑿𝒀𝒁"
        private const val BOLD_ITALIC_LOWER = "𝒂𝒃𝒄𝒅𝒆𝒇𝒈𝒉𝒊𝒋𝒌𝒍𝒎𝒏𝒐𝒑𝒒𝒓𝒔𝒕𝒖𝒗𝒘𝒙𝒚𝒛"
        private const val SCRIPT_UPPER = "𝒜ℬ𝒞𝒟ℰℱ𝒢ℋℐ𝒥𝒦ℒℳ𝒩𝒪𝒫𝒬ℛ𝒮𝒯𝒰𝒱𝒲𝒳𝒴𝒵"
        private const val SCRIPT_LOWER = "𝒶𝒷𝒸𝒹ℯ𝒻ℊ𝒽𝒾𝒿𝓀ℓ𝓂𝓃ℴ𝓅𝓆𝓇𝓈𝓉𝓊𝓋𝓌𝓍𝓎𝓏"
        private const val BOLD_SCRIPT_UPPER = "𝓐𝓑𝓒𝓓𝓔𝓕𝓖𝓗𝓘𝓙𝓚𝓛𝓜𝓝𝓞𝓟𝓠𝓡𝓢𝓣𝓤𝓥𝓦𝓧𝓨𝓩"
        private const val BOLD_SCRIPT_LOWER = "𝓪𝓫𝓬𝓭𝓮𝓯𝓰𝓱𝓲𝓳𝓴𝓵𝓶𝓷𝓸𝓹𝓺𝓻𝓼𝓽𝓾𝓿𝔀𝔁𝔂𝔃"
        private const val FRAKTUR_UPPER = "𝔄𝔅ℭ𝔇𝔈𝔉𝔊ℌℑ𝔍𝔎𝔏𝔐𝔑𝔒𝔓𝔔ℜ𝔖𝔗𝔘𝔙𝔚𝔛𝔜ℨ"
        private const val FRAKTUR_LOWER = "𝔞𝔟𝔠𝔡𝔢𝔣𝔤𝔥𝔦𝔧𝔨𝔩𝔪𝔫𝔬𝔭𝔮𝔯𝔰𝔱𝔲𝔳𝔴𝔵𝔶𝔷"
        private const val BOLD_FRAKTUR_UPPER = "𝕬𝕭𝕮𝕯𝕰𝕱𝕲𝕳𝕴𝕵𝕶𝕷𝕸𝕹𝕺𝕻𝕼𝕽𝕾𝕿𝖀𝖁𝖂𝖃𝖄𝖅"
        private const val BOLD_FRAKTUR_LOWER = "𝖆𝖇𝖈𝖉𝖊𝖋𝖌𝖍𝖎𝖏𝖐𝖑𝖒𝖓𝖔𝖕𝖖𝖗𝖘𝖙𝖚𝖛𝖜𝖝𝖞𝖟"
        private const val DOUBLE_STRUCK_UPPER = "𝔸𝔹ℂ𝔻𝔼𝔽𝔾ℍ𝕀𝕁𝕂𝕃𝕄ℕ𝕆ℙℚℝ𝕊𝕋𝕌𝕍𝕎𝕏𝕐ℤ"
        private const val DOUBLE_STRUCK_LOWER = "𝕒𝕓𝕔𝕕𝕖𝕗𝕘𝕙𝕚𝕛𝕜𝕝𝕞𝕟𝕠𝕡𝕢𝕣𝕤𝕥𝕦𝕧𝕨𝕩𝕪𝕫"
        private const val DOUBLE_STRUCK_DIGITS = "𝟘𝟙𝟚𝟛𝟜𝟝𝟞𝟟𝟠𝟡"
        private const val SANS_UPPER = "𝖠𝖡𝖢𝖣𝖤𝖥𝖦𝖧𝖨𝖩𝖪𝖫𝖬𝖭𝖮𝖯𝖰𝖱𝖲𝖳𝖴𝖵𝖶𝖷𝖸𝖹"
        private const val SANS_LOWER = "𝖺𝖻𝖼𝖽𝖾𝖿𝗀𝗁𝗂𝗃𝗄𝗅𝗆𝗇𝗈𝗉𝗊𝗋𝗌𝗍𝗎𝗏𝗐𝗑𝗒𝗓"
        private const val SANS_DIGITS = "𝟢𝟣𝟤𝟥𝟦𝟧𝟨𝟩𝟪𝟫"
        private const val SANS_BOLD_UPPER = "𝗔𝗕𝗖𝗗𝗘𝗙𝗚𝗛𝗜𝗝𝗞𝗟𝗠𝗡𝗢𝗣𝗤𝗥𝗦𝗧𝗨𝗩𝗪𝗫𝗬𝗭"
        private const val SANS_BOLD_LOWER = "𝗮𝗯𝗰𝗱𝗲𝗳𝗴𝗵𝗶𝗷𝗸𝗹𝗺𝗻𝗼𝗽𝗾𝗿𝘀𝘁𝘂𝘃𝘄𝘅𝘆𝘇"
        private const val SANS_BOLD_DIGITS = "𝟬𝟭𝟮𝟯𝟰𝟱𝟲𝟳𝟴𝟵"
        private const val SANS_ITALIC_UPPER = "𝘈𝘉𝘊𝘋𝘌𝘍𝘎𝘏𝘐𝘑𝘒𝘓𝘔𝘕𝘖𝘗𝘘𝘙𝘚𝘛𝘜𝘝𝘞𝘟𝘠𝘡"
        private const val SANS_ITALIC_LOWER = "𝘢𝘣𝘤𝘥𝘦𝘧𝘨𝘩𝘪𝘫𝘬𝘭𝘮𝘯𝘰𝘱𝘲𝘳𝘴𝘵𝘶𝘷𝘸𝘹𝘺𝘻"
        private const val SANS_BOLD_ITALIC_UPPER = "𝘼𝘽𝘾𝘿𝙀𝙁𝙂𝙃𝙄𝙅𝙆𝙇𝙈𝙉𝙊𝙋𝙌𝙍𝙎𝙏𝙐𝙑𝙒𝙓𝙔𝙕"
        private const val SANS_BOLD_ITALIC_LOWER = "𝙖𝙗𝙘𝙙𝙚𝙛𝙜𝙝𝙞𝙟𝙠𝙡𝙢𝙣𝙤𝙥𝙦𝙧𝙨𝙩𝙪𝙫𝙬𝙭𝙮𝙯"
        private const val MONOSPACE_UPPER = "𝙰𝙱𝙲𝙳𝙴𝙵𝙶𝙷𝙸𝙹𝙺𝙻𝙼𝙽𝙾𝙿𝚀𝚁𝚂𝚃𝚄𝚅𝚆𝚇𝚈𝚉"
        private const val MONOSPACE_LOWER = "𝚊𝚋𝚌𝚍𝚎𝚏𝚐𝚑𝚒𝚓𝚔𝚕𝚖𝚗𝚘𝚙𝚚𝚛𝚜𝚝𝚞𝚟𝚠𝚡𝚢𝚣"
        private const val MONOSPACE_DIGITS = "𝟶𝟷𝟸𝟹𝟺𝟻𝟼𝟽𝟾𝟿"
        private const val CIRCLED_UPPER = "ⒶⒷⒸⒹⒺⒻⒼⒽⒾⒿⓀⓁⓂⓃⓄⓅⓆⓇⓈⓉⓊⓋⓌⓍⓎⓏ"
        private const val CIRCLED_LOWER = "ⓐⓑⓒⓓⓔⓕⓖⓗⓘⓙⓚⓛⓜⓝⓞⓟⓠⓡⓢⓣⓤⓥⓦⓧⓨⓩ"
        private const val CIRCLED_DIGITS = "⓪①②③④⑤⑥⑦⑧⑨"
        private const val SMALL_CAPS_LOWER = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ"
        private const val FULLWIDTH_UPPER = "ＡＢＣＤＥＦＧＨＩＪＫＬＭＮＯＰＱＲＳＴＵＶＷＸＹＺ"
        private const val FULLWIDTH_LOWER = "ａｂｃｄｅｆｇｈｉｊｋｌｍｎｏｐｑｒｓｔｕｖｗｘｙｚ"
        private const val FULLWIDTH_DIGITS = "０１２３４５６７８９"
    }
}
