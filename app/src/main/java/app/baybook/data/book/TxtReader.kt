package app.baybook.data.book

import app.baybook.domain.book.SourceBook
import app.baybook.domain.book.TxtStructure
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * A plain-text book: its encoding found, then its structure ([TxtStructure]).
 *
 * TXT carries no encoding. A byte order mark settles it; otherwise strict UTF-8 is
 * tried first, because random bytes almost never decode as valid UTF-8. Failing that the
 * file is from a Chinese locale (GBK/GB18030, or Big5 for traditional characters) or a
 * Western one. Both Chinese encodings decode most byte sequences without complaint, so
 * which is right is told by how much of the result is everyday Chinese: the wrong one
 * turns text into rare characters. Android's ICU detector was weighed and left: it
 * misreads short Big5 text as GB18030.
 */
object TxtReader {

    fun read(file: File, name: String?): SourceBook {
        val text = decode(file.readBytes())
        val title = name?.substringBeforeLast('.')?.let(::titleFromName)?.ifBlank { null } ?: file.nameWithoutExtension
        return TxtStructure.of(text, title)
    }

    internal fun decode(bytes: ByteArray): String {
        bom(bytes)?.let { (charset, skip) -> return String(bytes, skip, bytes.size - skip, charset) }
        strict(bytes, Charsets.UTF_8)?.let { return it }
        val gb = strict(bytes, GB18030)
        val big5 = strict(bytes, BIG5)
        return when {
            gb != null && big5 != null -> if (everyday(big5) > everyday(gb)) big5 else gb
            gb != null -> gb
            big5 != null -> big5
            else -> String(bytes, WINDOWS_1252)
        }
    }

    private fun bom(b: ByteArray): Pair<Charset, Int>? = when {
        b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte() -> Charsets.UTF_8 to 3
        b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() -> Charsets.UTF_16LE to 2
        b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte() -> Charsets.UTF_16BE to 2
        else -> null
    }

    private fun strict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    /** Share of the first part of [text] made of the most common Chinese characters (simplified and traditional alike). */
    private fun everyday(text: String): Float {
        val sample = text.take(SAMPLE_CHARS)
        if (sample.isEmpty()) return 0f
        return sample.count { it in COMMON_SET }.toFloat() / sample.length
    }

    /** "《诡秘之主》作者：爱潜水的乌贼" names the book with its author attached. */
    private fun titleFromName(name: String): String {
        val quoted = BOOK_QUOTE.find(name)?.groupValues?.get(1)
        return (quoted ?: name.substringBefore("作者").substringBefore(" - ")).trim()
    }

    private val BOOK_QUOTE = Regex("《([^》]+)》")
    private val GB18030 = Charset.forName("GB18030")
    private val BIG5 = Charset.forName("Big5")
    private val WINDOWS_1252 = Charset.forName("windows-1252")
    private const val SAMPLE_CHARS = 20_000
    private val COMMON_SET by lazy { COMMON.toSet() }

    private const val COMMON =
        "的一是不了在人有我他这个们中来上大为和国地到以说时要就出会可也你对生能而子那得于着下自之年过发后作里用道行所然家种事成方多经么去法学如都同现当没动面起看定天分还进好小部其些主样理心她本前开但因只从想实日军者意无力它与长把机十民第公此已工使情明性知全三又关点正业外将两高间由问很最重并物手应战向头文体政美相见被利什二等产或新己制身果加西斯月话合回特代内信表化老给世位次度门任常先海通教儿原东声提立及比员解水名真论处走义各入几口认条平系气题活尔更别打女变四神总何电数安少报才结反受目太量再感建务做接必场件计管期市直德资命山金指克许统区保至队形社便空决治展马科司五基眼书非则听白却界达光放强即像难且权思王象完设式色路记南品住告类求据程北边死张该交规万取拉格望觉术领共确传师观清今切院让识候带导争运笑飞风步改收根干造言联持组每济车亲极林服快办议往元英士证近失转夫令准布始怎呢存未远叫台单影具罗字爱击流备兵连调深商算质团集百需价花党华城石级整府离况亚请技际约示复病息究线似官火断精满支视消越器容照须九增研写称企八功吗包片史委乎查轻易早曾除农找装广显吧阿李标谈吃图念六引历首医局突专费号尽另周较注语仅考落青随选列武红响虽推势参希古众构房半节土投某案黑维革划敌致陈律足态护七兴派孩验责营星够章音跟志底站严巴例防族供效续施留讲型料终答紧黄绝奇察母京段依批群项故按河米围江织害斗双境客纪采举杀攻父苏密低朝友诉止细愿千值仍男钱破网热助倒育属坐帝限船脸职速刻乐否刚威毛状率甚独球般普怕弹校苦创假久错承印晚兰试股拿脑预谁益阳若哪微尼继送急血惊伤素药适波夜省初喜卫源食险待述陆习置居劳财环排福纳欢雷警获模充负云停木游龙树疑层冷洲冲射略范竟句室异激汉村哈策演简卡罪判担州静退既衣您宗积余痛检差富灵协角占配征修皮挥胜降阶审沉坚善妈刘读啊超免压银买皇养伊怀执副乱抗犯追帮宣佛岁航优怪香著田铁控税左右份穿艺背阵草脚概恶块顿敢守酒岛托央户烈洋哥索胡款靠评版宝座释景顾弟登货互付伯慢欧换闻危忙核暗姐介坏讨丽良序升监临亮露永呼味野架域沙掉括舰鱼杂误湾吉减编楚肯测败屋跑梦散温困剑渐封救贵枪缺楼县尚毫移娘朋画班智亦耳恩短掌恐遗固席松秘谢鲁遇康虑幸均销钟诗藏赶剧票损忽巨炮旧端探湖录叶春乡附吸予礼港雨呀板庭妇归睛饭额含顺输摇招婚脱补谓督毒油疗旅泽材灭逐莫笔亡鲜词圣择寻厂睡博勒烟授诺伦岸奥唐卖俄炸载洛健堂旁宫喝借君禁阴园谋宋避抓荣姑孙逃牙束跳顶玉镇雪午练迫爷篇肉嘴馆遍凡础洞卷坦牛宁纸诸训私庄祖丝翻暴森塔默握戏隐熟骨访弱蒙歌店鬼软典欲萨伙遭盘爸扩盖弄雄稳忘亿刺拥徒姆杨齐赛趣曲刀床迎冰虚玩析窗醒妻透购替塞努休虎扬途侵刑绿兄迅套贸毕唯谷轮库迹尤竞街促延震弃甲伟麻川申缓潜闪售灯针哲络抵朱埃抱鼓植纯夏忍页杰筑折郑贝尊吴秀混臣雅振染盛怒舞圆搞狂措姓残秋培迷诚宽宇猛摆梅毁伸摩盟末乃悲拍丁赵侧距耐汽轻蓝"
}
