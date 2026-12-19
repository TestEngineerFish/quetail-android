// 记账内置种子分类/子分类的显示翻译层（#26 第四轮）：种子中文名落库不改写（同步协议与 iOS/PC 同一份），
// 但英语界面不能把存储的中文直接画出来。原则（产品经理定）：**存储名仍等于内置种子中文名时才翻译** ——
// 用户自己改过的名字是用户内容，原样显示。分类按 slug 对种子表；子分类没有 slug，按名字对种子子类表。
package com.geek.quetail.feature.money

import com.geek.quetail.R
import com.geek.quetail.app.uiStr

object MoneySeedNames {
    /** slug → (种子中文名, 资源键)。与 MoneyLocalRules.seedCats() 的种子表一一对应。 */
    internal val cats = mapOf(
        "food" to ("餐饮" to R.string.mcseed_food),
        "transport" to ("交通" to R.string.mcseed_transport),
        "shopping" to ("购物" to R.string.mcseed_shopping),
        "housing" to ("居住" to R.string.mcseed_housing),
        "daily" to ("日用" to R.string.mcseed_daily),
        "fun" to ("娱乐" to R.string.mcseed_fun),
        "medical" to ("医疗" to R.string.mcseed_medical),
        "study" to ("学习" to R.string.mcseed_study),
        "social" to ("人情" to R.string.mcseed_social),
        "other" to ("其他" to R.string.mcseed_other),
        "salary" to ("工资" to R.string.mcseed_salary),
        "bonus" to ("奖金" to R.string.mcseed_bonus),
        "parttime" to ("兼职" to R.string.mcseed_parttime),
        "invest" to ("理财" to R.string.mcseed_invest),
        "reimburse" to ("报销" to R.string.mcseed_reimburse),
        "redpack" to ("红包" to R.string.mcseed_redpack),
        "refund" to ("退款" to R.string.mcseed_refund),
        "other_in" to ("其他" to R.string.mcseed_other_in),
    )

    /** 种子子分类中文名 → 资源键（跨分类去重，「红包」这类重名共享一个键）。 */
    internal val subs = mapOf(
        "早餐" to R.string.msub_breakfast,
        "午餐" to R.string.msub_lunch,
        "晚餐" to R.string.msub_dinner,
        "外卖" to R.string.msub_takeout,
        "咖啡奶茶" to R.string.msub_coffee,
        "请客" to R.string.msub_treating,
        "打车" to R.string.msub_taxi,
        "公交地铁" to R.string.msub_transit,
        "加油" to R.string.msub_fuel,
        "停车" to R.string.msub_parking,
        "火车高铁" to R.string.msub_train,
        "机票" to R.string.msub_flights,
        "服饰" to R.string.msub_clothing,
        "数码" to R.string.msub_electronics,
        "家居" to R.string.msub_homegoods,
        "美妆" to R.string.msub_beauty,
        "房租房贷" to R.string.msub_rent,
        "水电燃气" to R.string.msub_utilities,
        "物业" to R.string.msub_property,
        "宽带" to R.string.msub_broadband,
        "生活用品" to R.string.msub_necessities,
        "母婴" to R.string.msub_baby,
        "宠物" to R.string.msub_pets,
        "订阅会员" to R.string.msub_subscriptions,
        "游戏" to R.string.msub_games,
        "观影演出" to R.string.msub_movies,
        "旅行" to R.string.msub_travel,
        "门诊" to R.string.msub_clinic,
        "药品" to R.string.msub_medicine,
        "体检" to R.string.msub_checkup,
        "保险" to R.string.msub_insurance,
        "书籍" to R.string.msub_books,
        "课程" to R.string.msub_courses,
        "软件工具" to R.string.msub_software,
        "红包" to R.string.msub_redpacket,
        "礼物" to R.string.msub_gifts,
        "请客送礼" to R.string.msub_gifting,
        "月薪" to R.string.msub_msalary,
        "年终" to R.string.msub_yearend,
        "差旅" to R.string.msub_biztravel,
        "办公" to R.string.msub_office,
    )

    /**
     * 分类显示名：存储名还等于这个 slug 的种子中文名（用户没改过）→ 按界面语言取资源；
     * 否则原样返回（用户改过的名字、别端写进来的自定义名都是用户内容）。
     */
    fun catDisplay(slug: String, storedName: String): String {
        val seed = cats[slug] ?: return storedName
        return if (storedName == seed.first) uiStr(seed.second) else storedName
    }

    /** 子分类显示名：仍等于某个种子子分类中文名 → 按界面语言取资源；否则原样。 */
    fun subDisplay(storedSub: String): String {
        val key = subs[storedSub] ?: return storedSub
        return uiStr(key)
    }
}
