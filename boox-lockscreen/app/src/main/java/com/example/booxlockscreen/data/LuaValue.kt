package com.example.booxlockscreen.data

sealed interface LuaValue {
    data class Num(val value: Double) : LuaValue
    data class Str(val value: String) : LuaValue
    data class Bool(val value: Boolean) : LuaValue
    data object Nil : LuaValue
    data class Table(val entries: List<Pair<String, LuaValue>>) : LuaValue {
        fun get(key: String): LuaValue? = entries.firstOrNull { it.first == key }?.second
        fun string(key: String): String? = (get(key) as? Str)?.value
        fun number(key: String): Double? = (get(key) as? Num)?.value
        fun int(key: String): Int? = (get(key) as? Num)?.value?.takeIf { it.isFinite() }?.toInt()
    }
}
