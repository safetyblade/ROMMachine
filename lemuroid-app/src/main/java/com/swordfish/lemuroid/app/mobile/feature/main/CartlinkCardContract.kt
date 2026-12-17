package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONObject

/** CL-C.01: bounded, declarative native cards. No executable expressions or remote assets. */
internal sealed interface CartlinkCard {
    val id: String

    data class Combo(override val id: String, val steps: List<Step>) : CartlinkCard

    data class Step(val input: String, val note: String)

    data class Checklist(override val id: String, val entries: List<Entry>) : CartlinkCard

    data class Entry(val id: String, val label: String)

    data class MapCard(override val id: String, val region: String, val markers: List<Marker>) : CartlinkCard

    data class Marker(val id: String, val label: String, val x: Double, val y: Double)

    data class Progress(override val id: String, val label: String, val target: Int, val initial: Int) : CartlinkCard

    data class Calculator(
        override val id: String,
        val operation: String,
        val left: String,
        val right: String,
        val unit: String,
        val initialLeft: Double,
        val initialRight: Double,
    ) : CartlinkCard

    data class Comparison(override val id: String, val unit: String, val values: List<Value>) : CartlinkCard

    data class Value(val label: String, val value: Double)
}

internal object CartlinkCardContract {
    private val idPattern = Regex("[a-z0-9][a-z0-9-]{0,63}")
    private val operations = setOf("add", "subtract", "multiply", "divide", "percent")

    fun parse(raw: String): CartlinkCard? =
        runCatching {
            require(raw.toByteArray().size <= 3000)
            val obj = JSONObject(raw)

            fun text(
                o: JSONObject,
                key: String,
                max: Int,
                optional: Boolean = false,
            ): String {
                val value = if (optional && !o.has(key)) "" else o.get(key) as String
                require(value.length <= max && (optional || value.isNotBlank()))
                require(value.none { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' })
                return value
            }

            fun id(o: JSONObject): String = text(o, "id", 64).also { require(idPattern.matches(it)) }

            fun rows(
                key: String,
                max: Int,
            ): List<JSONObject> {
                val a = obj.getJSONArray(key)
                require(a.length() in 1..max)
                return (0 until a.length()).map { a.getJSONObject(it) }
            }

            fun number(
                o: JSONObject,
                key: String,
            ): Double {
                val n = (o.get(key) as Number).toDouble()
                require(n.isFinite() && kotlin.math.abs(n) <= 1_000_000)
                return n
            }

            fun int(key: String): Int {
                val n = number(obj, key)
                require(n == n.toInt().toDouble())
                return n.toInt()
            }

            fun keys(
                o: JSONObject,
                vararg allowed: String,
            ) {
                require(o.keys().asSequence().all { it in allowed })
            }
            val cardId = id(obj)
            when (text(obj, "kind", 16)) {
                "combo" -> {
                    keys(obj, "id", "kind", "steps")
                    CartlinkCard.Combo(
                        cardId,
                        rows("steps", 24).map {
                            keys(it, "input", "note")
                            CartlinkCard.Step(text(it, "input", 32), text(it, "note", 64, true))
                        },
                    )
                }
                "checklist" -> {
                    keys(obj, "id", "kind", "entries")
                    val entries =
                        rows("entries", 16).map {
                            keys(it, "id", "label")
                            CartlinkCard.Entry(id(it), text(it, "label", 80))
                        }
                    require(entries.map { it.id }.distinct().size == entries.size)
                    CartlinkCard.Checklist(cardId, entries)
                }
                "map" -> {
                    keys(obj, "id", "kind", "region", "markers")
                    val markers =
                        rows("markers", 16).map {
                            keys(it, "id", "label", "x", "y")
                            CartlinkCard.Marker(
                                id(it),
                                text(it, "label", 64),
                                number(it, "x").also { n -> require(n in 0.0..1.0) },
                                number(it, "y").also { n -> require(n in 0.0..1.0) },
                            )
                        }
                    require(markers.map { it.id }.distinct().size == markers.size)
                    CartlinkCard.MapCard(cardId, text(obj, "region", 64), markers)
                }
                "progress" -> {
                    keys(obj, "id", "kind", "label", "target", "initial")
                    val target = int("target")
                    val initial = int("initial")
                    require(target in 1..1_000_000 && initial in 0..target)
                    CartlinkCard.Progress(cardId, text(obj, "label", 64), target, initial)
                }
                "calculator" -> {
                    keys(obj, "id", "kind", "operation", "left", "right", "unit", "initialLeft", "initialRight")
                    val op = text(obj, "operation", 16)
                    require(op in operations)
                    CartlinkCard.Calculator(
                        cardId,
                        op,
                        text(obj, "left", 32),
                        text(obj, "right", 32),
                        text(obj, "unit", 16, true),
                        number(obj, "initialLeft"),
                        number(obj, "initialRight"),
                    )
                }
                "comparison" -> {
                    keys(obj, "id", "kind", "unit", "values")
                    CartlinkCard.Comparison(
                        cardId,
                        text(obj, "unit", 16, true),
                        rows("values", 8).map {
                            keys(it, "label", "value")
                            CartlinkCard.Value(text(it, "label", 48), number(it, "value"))
                        },
                    )
                }
                else -> error("Unsupported card kind")
            }
        }.getOrNull()

    fun calculate(
        operation: String,
        left: Double,
        right: Double,
    ): Double? {
        if (!left.isFinite() || !right.isFinite() || kotlin.math.abs(left) > 1_000_000 ||
            kotlin.math.abs(right) > 1_000_000
        ) {
            return null
        }
        val result =
            when (operation) {
                "add" -> left + right
                "subtract" -> left - right
                "multiply" -> left * right
                "divide" -> if (right == 0.0) return null else left / right
                "percent" -> left * right / 100.0
                else -> return null
            }
        return result.takeIf { it.isFinite() }
    }
}
