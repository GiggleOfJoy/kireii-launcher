package kireii.launcher.system

import android.graphics.Paint
import kireii.launcher.R

/**
 * Old-school Japanese faces and signs, as Japanese flip phones offered them
 * between about 2004 and 2009. Chosen after the lists printed in the manuals
 * of that time; no phone's data is copied.
 */
object Kaomoji {
    class Group(val title: Int, val signs: List<String>)

    /** One face per entry; two spaces between them, as faces may hold one. */
    private fun faces(text: String) =
        text.trim().split(Regex("\\s{2,}")).filter { it.isNotEmpty() }.distinct()

    private val all: List<Group> by lazy {
        listOf(
            Group(R.string.c_k_deco, faces("""
                °❀⋆.ೃ࿔*:･  . ݁₊ ⊹ . ݁˖ . ݁  ⋆˚✿˖°  ₊˚⊹♡  ⋆｡°✩  ✧˖°.  ⋆⭒˚.⋆  ˚₊‧✩‧₊˚  ˗ˏˋ ♡ ˎˊ˗
                ‧₊˚❀༉‧₊˚.  ˚₊‧꒰ა ☆ ໒꒱ ‧₊˚  ｡ﾟ☁｡ﾟ  ☆彡  ★彡  ･ﾟ☆  *:･ﾟ☆  ☆ﾟ･:*  ｡.:*☆  ☆*:.｡
                ･*:.｡  ｡.:*･  °･*  *･°  ♪*ﾟ  ﾟ*♪  ｡ﾟ+.  .+ﾟ｡  +*:ﾟ  ﾟ:*+  …☆  ☆…  。o○  ○o。  *♡*
                ♡･ﾟ  ﾟ･♡  .*♡  ♡*.  ♪･:*  *:･♪  ･:*:･ﾟ★  ★ﾟ･:*:･  ☆:*･゜  †♡†  ◇･ﾟ  ﾟ･◇  ∞♡∞
                *:..｡o○☆  ☆○o｡..:*  ‥…━━━☆  ☆━━━…‥  ━━☆・‥…━━━☆  ･:*:･ﾟ★,｡･:*:･ﾟ☆
            """)),
            Group(R.string.b_k_happy, faces("""
                (^-^)  (^^)  (^o^)  (^O^)  (*^_^*)  (o^_^o)  (^-^)v  (^^)v  (^_^)v  v(^o^)
                V(^0^)  (^O^)/  ＼(^o^)／  ヽ(^o^)丿  ヾ(^▽^)ﾉ  ヽ(´ー｀)ノ  (*⌒▽⌒*)  (=⌒ー⌒=)
                ( ´∀｀)  (･∀･)  (≧∀≦)  ヽ(≧▽≦)/  o(^o^)o  ((o(^-^)o))  d=(^o^)=b  (@^0^@)
                (^･^)  )^o^(  ( ´艸｀)  (o^o^o)  (☆▽☆)  (^Q^)/  (・∀・)イイ!!
            """)),
            Group(R.string.b_k_hello, faces("""
                (^^)/  (^-^)/  (^_^)/  (*^-^)ﾉ  (｡･_･｡)ﾉ  (=ﾟωﾟ)ﾉ  ～('-'*)  (^^)/~  (^_^)/~~
                (^^)/~~~  (T_T)/~  (^^)ﾉｼ  ヾ(^_^) byebye!!  ('◇')ゞ  (｀_´)ゞ  ('-^*)ok  (o^-')b
                (≧ω≦)b  (^.^)b  (・∀・∩)  m(__)m  m(_ _)m  _(._.)_  <(_ _)>  (^人^)  (￣人￣)
                ＼(^_^ )( ^_^)／
            """)),
            Group(R.string.b_k_love, faces("""
                (^3^)/  (^з^)/ﾁｭｯ  (^ε^)-☆Chu!!  (^_-)  (^_-)-☆  (*^.^*)  (#^.^#)  (〃▽〃)
                (*'-')  ('∇')  (*´д｀*)  f(^_^)  (^^ゞ  (〃⌒ー⌒〃)  (´ω｀*)  (*´∀｀*)  (♡o♡)
                (*´ω｀*)  (^-^)人(^-^)  ( i_i)＼(^_^)
            """)),
            Group(R.string.b_k_sad, faces("""
                (T_T)  (;_;)  (;O;)  (T^T)  (T-T)  (T0T)  (>_<)  (>_<｡)  (/_;)  (/_･､)  (ﾉ_･｡)
                (つд｀)  (；´д⊂)  (´･ω･｀)  ｡･ﾟ･(ﾉД`)･ﾟ･｡  (+_+)  (x_x;)  _|￣|○  (´ヘ｀;)
                (；-_-)=3  ～～(m´Д｀)m
            """)),
            Group(R.string.b_k_angry, faces("""
                (｀´)  (-_-#)  (-_-メ)  (;-_-+  (●｀ε´●)  ヽ(*｀Д´)ノ  (ノ｀△´)ノ  Ψ(｀◇´)Ψ
                o-_-)=○☆  (ノ-"-)ノ~┻━┻  (-"-;)  (-.-")凸  (´ー｀)  (￣＾￣)  (｀・ω・´)
            """)),
            Group(R.string.b_k_surprised, faces("""
                (*_*)  (@_@)  (@_@;)  (・o・)  (ﾟoﾟ)  (ﾟoﾟ;;  (ﾟДﾟ)  (￣□￣;)!!  Σ(ﾟ□ﾟ;)
                Σ(￣□￣)!  ヽ(ﾟロﾟ;)ノ  (・・?  (?_?)  (・・;)  (・_・;)  (◎-◎;)  (-_☆)  (☆。☆)
                (((ﾟдﾟ;)))
            """)),
            Group(R.string.b_k_sweat, faces("""
                (^^;)  (^_^;)  (^-^;  ^_^;  ^^;  (^o^;  (;^_^A  (-_-;)  (~_~;)  (=_=;)  (*_*;
                σ(^_^;)?  w=(ﾟoﾟ)=w  O(><;)(;><)O  (ﾟДﾟ;≡;ﾟДﾟ)  ((○(>_<)○))  ε=┌( ･_･)┘
                ≡≡≡ﾍ(*--)ﾉ  (^_^;)))))))ｺｿｺｿ…  (;¬_¬)ｼﾞｰ  (・_・|  [壁]_-)
            """)),
            Group(R.string.b_k_cosy, faces("""
                (-_-)zzz  (-_-)zz  (_ _).oO  (UoU)  ＼(~o~)／  ( ^-^)_旦～  (^^)/▽☆▽＼(^^)
                (￣～￣)  (´¬`)  (´□`)  ♪～(￣ε￣)  (~▽~@)♪♪♪  (-｡-)y-ﾟﾟﾟ  ( ﾟ∇^)] ﾓｼﾓｼ
                φ(..)  φ(._.)ﾒﾓﾒﾓ  p(^-^)q  p(^^)q  ( ・∀・)つ  (^^)//ﾟﾟﾟ  !(^^)!
            """)),
            Group(R.string.b_k_animals, faces("""
                (=^･^=)  (=^・^=)  (^(ｴ)^)  (´(ｪ)｀)  U^ｴ^U  Uo･ｪ･oU  (-Q-)  )^o^(  >°))))彡
                <°)))彡  くコ:彡  ミ・。・ミ  (・(ｪ)・)  (・θ・)
            """)),
            Group(R.string.b_symbols, SYMBOLS.map { it.toString() }.distinct())
        )
    }

    private const val SYMBOLS =
        "♪♫♬♩♡♥☆★○●◎◇◆△▲▽▼□■※♨☀☁☂☃☾☽✿❀❁✦✧→←↑↓⇒⇔～ー〃々〆ゞヾ彡ミ" +
            "ﾉヽ丿ゝづつ凸旦∀∇∩∪⊂⊃∞∴♂♀°ﾟ｡･´｀¨≧≦≡┻━┓┏ω∑σφψεдз「」『』【】〈〉《》"

    private val paint = Paint()

    /** Only what this phone can show, and what [fits] where it is needed. */
    fun groups(fits: (String) -> Boolean): List<Group> = all.map { group ->
        Group(group.title, group.signs.filter { sign ->
            fits(sign) && sign.codePoints().toArray().all {
                it == ' '.code || paint.hasGlyph(String(Character.toChars(it)))
            }
        })
    }.filter { it.signs.isNotEmpty() }
}
