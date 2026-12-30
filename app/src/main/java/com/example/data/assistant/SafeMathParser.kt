package com.example.data.assistant

import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt

internal object SafeMathParser {
    fun evaluate(expression: String): Double? {
        return try {
            val cleaned = expression.replace("\\s+".toRegex(), "")
            Parser(cleaned).parse()
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(private val src: String) {
        private var pos = -1
        private var ch = 0

        private fun nextChar() {
            ch = if (++pos < src.length) src[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < src.length) throw IllegalArgumentException("Unexpected char: ${ch.toChar()}")
            return x
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+'.code) -> x + parseTerm()
                    eat('-'.code) -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*'.code) -> x * parseFactor()
                    eat('/'.code) -> x / parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()

            var x: Double
            val startPos = pos
            when {
                eat('('.code) -> {
                    x = parseExpression()
                    eat(')'.code)
                }
                ch in '0'.code..'9'.code || ch == '.'.code -> {
                    while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
                    x = src.substring(startPos, pos).toDouble()
                }
                ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code -> {
                    while (ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code) nextChar()
                    val func = src.substring(startPos, pos).lowercase(Locale.ROOT)
                    x = parseFactor()
                    x = when (func) {
                        "sqrt" -> sqrt(x)
                        else -> throw IllegalArgumentException("Unknown function: $func")
                    }
                }
                else -> throw IllegalArgumentException("Unexpected character")
            }

            if (eat('^'.code)) x = x.pow(parseFactor())
            return x
        }
    }
}
