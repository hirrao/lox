package com.hirrao.klox

import com.hirrao.klox.initializer.initNativeFunctions
import com.hirrao.klox.interpreter.Interpreter
import com.hirrao.klox.interpreter.LoxCallable
import com.hirrao.klox.interpreter.LoxClass
import com.hirrao.klox.interpreter.LoxFunction
import com.hirrao.klox.interpreter.LoxInstance
import com.hirrao.klox.interpreter.LoxRuntimeError
import com.hirrao.klox.parser.Environment
import com.hirrao.klox.scanner.Scanner
import com.hirrao.klox.syntax.AstPrinter
import com.hirrao.klox.syntax.Expressions
import com.hirrao.klox.syntax.Statements
import com.hirrao.klox.token.Token
import com.hirrao.klox.token.TokenType

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class KotlinSafetyTest {
    private fun token(name: String) = Token(TokenType.IDENTIFIER, name, null, 1)

    @BeforeTest
    @AfterTest
    fun resetErrors() {
        Lox.hadError = false
        Lox.hadRuntimeError = false
    }

    @Test
    fun nilVariableShadowsOuterValue() {
        val outer = Environment().apply { define("value", 42.0) }
        val inner = Environment(outer).apply { define("value", null) }
        assertNull(inner[token("value")])
        assertEquals(42.0, outer[token("value")])
    }

    @Test
    fun nilGlobalIsDefined() {
        val environment = Environment().apply { define("value", null) }
        assertNull(environment[token("value")])
        environment[token("value")] = 7.0
        assertEquals(7.0, environment[token("value")])
    }

    @Test
    fun undefinedVariableStillReportsLoxError() {
        val name = token("missing")
        val error = assertFailsWith<LoxRuntimeError> { Environment()[name] }
        assertSame(name, error.token)
    }

    @Test
    fun nilFieldShadowsMethod() {
        val name = token("method")
        val method = LoxFunction(Statements.Function(name, emptyList(), emptyList()), Environment())
        val instance = LoxInstance(LoxClass("Example", mapOf("method" to method)))
        assertTrue(instance[name] is LoxFunction)
        instance[name] = null
        assertNull(instance[name])
    }

    @Test
    fun nilFieldWithoutMethodIsDefined() {
        val instance = LoxInstance(LoxClass("Example", emptyMap()))
        instance[token("field")] = null
        assertNull(instance[token("field")])
        assertFailsWith<LoxRuntimeError> { instance[token("missing")] }
    }

    @Test
    fun invalidScopeDepthHasDiagnostic() {
        val environment = Environment()
        assertFailsWith<IllegalArgumentException> { environment.ancestor(-1) }
        val error = assertFailsWith<IllegalStateException> { environment.ancestor(1) }
        assertTrue(error.message.orEmpty().contains("Scope distance 1"))
    }

    @Test
    fun validScopeLookupAndAssignmentAreUnchanged() {
        val outer = Environment().apply { define("value", 1.0) }
        val inner = Environment(outer)
        assertSame(inner, inner.ancestor(0))
        assertSame(outer, inner.ancestor(1))
        assertEquals(1.0, inner[1, "value"])
        inner[1, token("value")] = 2.0
        assertEquals(2.0, outer[token("value")])
    }

    @Test
    fun unicodeDigitsReportScannerErrorInsteadOfThrowing() {
        // Char.isDigit accepts these, but Double parsing does not.
        val tokens = Scanner("١٢; 3;").scanTokens()
        assertTrue(Lox.hadError)
        assertEquals(listOf(3.0), tokens.filter { it.type == TokenType.NUMBER }.map { it.literal })
        assertEquals(TokenType.EOF, tokens.last().type)
    }

    @Test
    fun ordinaryNumbersStillScan() {
        val tokens = Scanner("12 3.5").scanTokens()
        assertFalse(Lox.hadError)
        assertEquals(listOf(12.0, 3.5), tokens.dropLast(1).map { it.literal })
    }

    @Test
    fun unsupportedSuperUsesRuntimeErrorChannel() {
        val interpreter = Interpreter()
        val expression = Expressions.Super(Token(TokenType.SUPER, "super", null, 1), token("method"))
        interpreter.interpret(listOf(Statements.Expression(expression)))
        assertTrue(Lox.hadRuntimeError)
    }

    @Test
    fun astPrinterPreservesSupportedOutputAndDiagnosesUnsupportedNodes() {
        val expression = Expressions.Binary(
            Expressions.Literal(1.0),
            Token(TokenType.PLUS, "+", null, 1),
            Expressions.Grouping(Expressions.Literal(null)),
        )
        assertEquals("(+ 1.0 (Group nil))", AstPrinter.printAst(expression))
        assertFailsWith<IllegalArgumentException> { AstPrinter.printAst(Expressions.Variable(token("value"))) }
    }

    @Test
    fun nativePrintingKeepsFormattingAndNewlineDistinction() {
        val interpreter = Interpreter().apply { initNativeFunctions() }
        val output = ByteArrayOutputStream()
        val original = System.out
        try {
            PrintStream(output).use { stream ->
                System.setOut(stream)
                val print = interpreter.globals[token("print")] as LoxCallable
                val println = interpreter.globals[token("println")] as LoxCallable
                print.call(interpreter, listOf(1.0))
                print.call(interpreter, listOf(null))
                println.call(interpreter, listOf(2.5))
            }
        } finally {
            System.setOut(original)
        }
        assertEquals("1nil2.5${System.lineSeparator()}", output.toString())
    }
}
