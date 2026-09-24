package com.hirrao.klox.interpreter

import com.hirrao.klox.token.Token

class LoxClass(val name: String, val methods: Map<String, LoxFunction>) : LoxCallable {
    override val arity: Int
        get() = findMethod("init")?.arity ?: 0
    override fun toString() = name
    override fun call(interpreter: Interpreter, arguments: List<Any?>): LoxInstance {
        val instance = LoxInstance(this)
        val initializer = findMethod("init")
        initializer?.bind(instance)?.call(interpreter, arguments)
        return instance
    }

    fun findMethod(name: String) = methods[name]
}

class LoxInstance(val loxClass: LoxClass) {
    private val field = mutableMapOf<String, Any?>()
    override fun toString() = "${loxClass.name} instance"
    operator fun get(name: Token): Any? {
        if (name.lexeme in field) return field[name.lexeme]
        return loxClass.findMethod(name.lexeme)?.bind(this)
            ?: throw LoxRuntimeError(name, "Undefined property '${name.lexeme}'.")
    }
    operator fun set(name: Token, value: Any?) {
        field[name.lexeme] = value
    }
}
