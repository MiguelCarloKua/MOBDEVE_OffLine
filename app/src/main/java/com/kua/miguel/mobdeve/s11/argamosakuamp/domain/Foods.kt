package com.kua.miguel.mobdeve.s11.argamosakuamp.domain

/** Aisles every phone starts with. The ids are shared by all phones, so they never change. */
object Aisles {
    const val OTHER = "other"
    val icons = listOf("fruit", "bakery", "dairy", "meat", "pantry", "frozen", "drinks", "home", "health", "baby", "pet", "other")
    val starters = listOf("fruit", "bakery", "dairy", "meat", "pantry", "home")
}

private val words: Map<String, List<String>> = mapOf(
    "fruit" to listOf("apple", "banana", "mango", "orange", "grape", "melon", "watermelon", "pineapple", "calamansi", "lemon", "avocado", "papaya",
        "tomato", "onion", "garlic", "ginger", "potato", "carrot", "cabbage", "lettuce", "kangkong", "pechay", "eggplant", "talong", "sitaw", "okra",
        "ampalaya", "kalabasa", "squash", "sayote", "cucumber", "pepper", "saging", "mangga", "kamatis", "sibuyas", "bawang", "luya", "malunggay"),
    "bakery" to listOf("bread", "pandesal", "bun", "cake", "ensaymada", "loaf", "tinapay", "croissant", "bagel", "tasty"),
    "dairy" to listOf("milk", "egg", "cheese", "butter", "yogurt", "yoghurt", "cream", "margarine", "gatas", "itlog", "keso"),
    "meat" to listOf("chicken", "pork", "beef", "fish", "bangus", "tilapia", "galunggong", "shrimp", "squid", "manok", "baboy", "baka", "isda",
        "longganisa", "tocino", "hotdog", "bacon", "ham", "sausage", "liempo", "giniling", "tuyo"),
    "pantry" to listOf("rice", "pasta", "oil", "sugar", "salt", "vinegar", "sauce", "noodle", "canned", "tuna", "sardines", "flour", "coffee",
        "tea", "cereal", "oats", "beans", "spaghetti", "bigas", "mantika", "asukal", "asin", "suka", "toyo", "patis", "pancit", "biscuit", "juice",
        "water", "soda", "peanut", "honey", "ketchup", "mayonnaise", "corned"),
    "home" to listOf("soap", "detergent", "bleach", "tissue", "sponge", "trash", "foil", "battery", "candle", "shampoo", "toothpaste", "sabon",
        "conditioner", "napkin", "cleaner", "lightbulb", "matches"),
)

private fun has(key: String, word: String) =
    key.split(' ', '-').any { it == word || it == word + "s" || it == word + "es" || (word.endsWith("s") && it == word.dropLast(1)) }

/** Goes by the last word it knows, so "dish soap" is household and "apple juice" is pantry. */
fun guessAisle(name: String): String {
    val parts = nameKey(name).split(' ', '-').filter { it.isNotEmpty() }
    for (part in parts.asReversed()) for ((aisle, list) in words) if (list.any { has(part, it) }) return aisle
    return Aisles.OTHER
}

/** Name of the drawing for a food we have drawn, or null. */
fun artFor(name: String): String? {
    val parts = nameKey(name).split(' ', '-')
    val last = parts.lastOrNull { it.isNotEmpty() } ?: return null
    fun any(vararg w: String) = w.any { has(last, it) }
    return when {
        any("banana", "saging", "saba", "lakatan") -> "bananas"
        any("bread", "loaf", "tinapay") -> "bread"
        any("milk", "gatas") -> "milk"
        any("egg", "itlog") -> "eggs"
        any("rice", "bigas") -> "rice"
        any("pasta", "spaghetti") -> "pasta"
        any("oil", "mantika") -> "oil"
        any("mango", "mangga") -> "mangoes"
        else -> null
    }
}
