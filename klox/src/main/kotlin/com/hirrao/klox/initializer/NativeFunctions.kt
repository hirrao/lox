package com.hirrao.klox.initializer

import com.hirrao.klox.interpreter.Interpreter
import com.hirrao.klox.interpreter.LoxCallable

import kotlin.math.floor

fun Interpreter.defineNativeFunction(name: String, arity: Int, fn: (Interpreter, List<Any?>) -> Any?) =
    this.globals.define(name, createNativeFunction(arity, fn))

fun createNativeFunction(arity: Int, fn: (Interpreter, List<Any?>) -> Any?) = object : LoxCallable {
    override val arity = arity
    override fun call(interpreter: Interpreter, arguments: List<Any?>): Any? = fn(interpreter, arguments)
    override fun toString() = "<native fn>"
}

private fun Any?.formatLoxValue(): String = when (this) {
    null -> "nil"
    is Double -> if (floor(this) == this) toInt().toString() else toString()
    else -> toString()
}

fun Interpreter.initNativeFunctions() {
    defineNativeFunction("clock", 0) { _, _ -> System.currentTimeMillis() / 1000.0 }
    defineNativeFunction("print", 1) { _, args -> print(args[0].formatLoxValue()) }
    defineNativeFunction("println", 1) { _, args -> println(args[0].formatLoxValue()) }
}
