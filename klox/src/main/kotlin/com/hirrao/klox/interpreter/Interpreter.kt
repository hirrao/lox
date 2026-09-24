package com.hirrao.klox.interpreter

import com.hirrao.klox.Lox
import com.hirrao.klox.parser.Environment
import com.hirrao.klox.syntax.Expressions
import com.hirrao.klox.syntax.Statements
import com.hirrao.klox.token.Token
import com.hirrao.klox.token.TokenType.*

class Interpreter {
    val globals = Environment()
    private val locals = mutableMapOf<Expressions, Int>()

    fun interpret(statements: List<Statements>) {
        try {
            statements.forEach { execute(it, globals) }
        } catch (error: LoxRuntimeError) {
            Lox.runtimeError(error)
        }
    }

    fun resolve(expression: Expressions, depth: Int) {
        locals[expression] = depth
    }

    fun evaluate(expr: Expressions, environment: Environment): Any? {
        when (expr) {
            is Expressions.AnonymousFunction -> {
                return LoxAnonymousFunction(expr.params, expr.body, environment)
            }
            is Expressions.Assign -> {
                val value = evaluate(expr.value, environment)
                val distance = locals[expr]
                if (distance != null) environment[distance, expr.name] = value else globals[expr.name] = value
                return value
            }

            is Expressions.Binary -> {
                val left = evaluate(expr.left, environment)
                val right = evaluate(expr.right, environment)
                return when (expr.operator.type) {
                    MINUS -> {
                        checkNumberOperand(expr.operator, left, right)
                        left as Double - right as Double
                    }

                    SLASH -> {
                        checkNumberOperand(expr.operator, left, right)
                        left as Double / right as Double
                    }

                    STAR -> {
                        checkNumberOperand(expr.operator, left, right)
                        left as Double * right as Double
                    }

                    PLUS -> when (left) {
                        is Double if right is Double -> left + right
                        is String if right is String -> left + right
                        else -> throw LoxRuntimeError(expr.operator, "Operands must be two numbers or two strings.")
                    }

                    GREATER -> {
                        checkNumberOperand(expr.operator, left, right)
                        left as Double > right as Double
                    }

                    GREATER_EQUAL -> {
                        checkNumberOperand(expr.operator, left, right)
                        left as Double >= right as Double
                    }

                    LESS -> {
                        checkNumberOperand(expr.operator, left, right)
                        (left as Double) < right as Double
                    }

                    LESS_EQUAL -> {
                        checkNumberOperand(expr.operator, left, right)
                        left as Double <= right as Double
                    }

                    BANG_EQUAL -> left != right
                    EQUAL_EQUAL -> left == right
                    COMMA -> right
                    else -> null
                }
            }

            is Expressions.Call -> {
                val callee = evaluate(expr.callee, environment)
                val arguments = expr.arguments.map { evaluate(it, environment) }
                val function = callee as? LoxCallable
                    ?: throw LoxRuntimeError(
                        expr.paren,
                        "Can only call functions and classes.",
                    )
                if (arguments.size !=
                    function.arity
                ) {
                    throw LoxRuntimeError(
                        expr.paren,
                        "Expected ${function.arity} arguments but got ${arguments.size}.",
                    )
                }
                return function.call(this, arguments)
            }
            is Expressions.Get -> {
                val obj = evaluate(expr.obj, environment)
                return (
                    obj as? LoxInstance ?: throw LoxRuntimeError(
                        expr.name,
                        "Only instances have properties.",
                    )
                    )[expr.name]
            }
            is Expressions.Grouping -> return evaluate(expr.expression, environment)
            is Expressions.Literal -> return expr.value
            is Expressions.Logical -> {
                val left = evaluate(expr.left, environment)
                when (expr.operator.type) {
                    OR -> if (expr.left.isTruthy()) return left
                    else -> if (!expr.left.isTruthy()) return left
                }
                return evaluate(expr.right, environment)
            }
            is Expressions.Set -> {
                val obj = evaluate(expr.obj, environment)
                if (obj !is LoxInstance) throw LoxRuntimeError(expr.name, "Only instances have fields.")
                val value = evaluate(expr.value, environment)
                obj[expr.name] = value
                return value
            }
            is Expressions.Ternary -> {
                val left = evaluate(expr.left, environment)
                return if (left.isTruthy()) evaluate(expr.medium, environment) else evaluate(expr.right, environment)
            }
            is Expressions.This -> {
                val distance = locals[expr]
                return if (distance != null) environment[distance, expr.keyword.lexeme] else globals[expr.keyword]
            }
            is Expressions.Unary -> {
                val right = evaluate(expr.right, environment)
                return when (expr.operator.type) {
                    MINUS -> {
                        checkNumberOperand(expr.operator, right)
                        -(right as Double)
                    }

                    BANG -> {
                        right.isTruthy()
                    }

                    else -> null
                }
            }

            is Expressions.Variable -> {
                val distance = locals[expr]
                return if (distance != null) environment[distance, expr.name.lexeme] else globals[expr.name]
            }

            is Expressions.Super -> throw LoxRuntimeError(expr.keyword, "'super' is not implemented.")
            Expressions.None -> error("Cannot evaluate an empty expression.")
        }
    }

    fun execute(statement: Statements, environment: Environment) {
        when (statement) {
            is Statements.Block -> {
                val env = Environment(environment)
                statement.statements.forEach {
                    execute(it, env)
                }
            }
            is Statements.Class -> {
                environment.define(statement.name.lexeme, null)
                val methods = statement.methods.associate { method ->
                    method.name.lexeme to LoxFunction(method, environment, method.name.lexeme == "init")
                }
                val loxClass = LoxClass(statement.name.lexeme, methods)
                environment[statement.name] = loxClass
            }
            is Statements.Expression -> evaluate(statement.expression, environment)
            is Statements.Function -> {
                val function = LoxFunction(statement, environment)
                environment.define(statement.name.lexeme, function)
            }
            is Statements.If -> {
                if (evaluate(statement.condition, environment).isTruthy()) {
                    execute(statement.thenBranch, environment)
                } else if (statement.elseBranch != null) {
                    execute(statement.elseBranch, environment)
                }
            }
            is Statements.Return -> {
                throw Return(statement.value?.let { evaluate(it, environment) }, statement.keyword)
            }
            is Statements.Var -> {
                val value = statement.initializer?.let { evaluate(it, environment) }
                environment.define(statement.name.lexeme, value)
            }
            is Statements.While -> {
                while (evaluate(statement.condition, environment).isTruthy()) {
                    execute(statement.body, environment)
                }
            }

            Statements.None -> error("Cannot execute a statement produced by a parse error.")
        }
    }

    private fun checkNumberOperand(operator: Token, vararg operand: Any?) = operand.forEach {
        if (it !is Double) throw LoxRuntimeError(operator, "Operand must be a number.")
    }

    private fun Any?.isTruthy(): Boolean = when (this) {
        null -> false
        is Boolean -> this
        else -> true
    }
}
