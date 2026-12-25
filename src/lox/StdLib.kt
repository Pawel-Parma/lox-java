package lox

import lox.token.Token

class StdLib {
    private val stdLib = Environment()

    fun defineStdLib() {
        stdLib.define("clock", object : LoxCallable {
            override fun arity(): Int {
                return 0
            }

            override fun call(interpreter: Interpreter?, arguments: List<Any?>?): Any {
                return System.currentTimeMillis().toDouble() / 1000.0
            }

            override fun toString(): String {
                return "<native fn>"
            }
        })
    }

    fun get(name: Token): Any? {
        return stdLib[name]
    }

    fun set(name: Token, value: Any?) {
        throw RuntimeError(name, "Cannot assign to a standard library")
    }
}