/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.ofbiz.base.util;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import org.codehaus.groovy.control.CompilationFailedException;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import groovy.lang.Binding;
import groovy.lang.GroovyShell;

public class GroovyUtilTests {

    /**
     * GroovyUtil.parseClass() backs ScriptUtil.parseScript(), which is what FlexibleStringExpander uses to
     * compile every {@code ${groovy:...}} substring it finds -- including ones that originate from a
     * caller-supplied string reaching FlexibleStringExpander.expandString() before any application-level
     * fix strips that call out. Before the fix, parseClass() used a GroovyClassLoader with no
     * SecureASTCustomizer, so this construction compiled cleanly. ProcessBuilder is java.lang, so no
     * import statement is needed to reach it -- an import denylist alone would not catch this.
     */
    @Test
    public void parseClassRejectsProcessBuilderConstruction() {
        String maliciousScript = "new ProcessBuilder(['id']).start()";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(maliciousScript),
                "GroovyUtil.parseClass() must refuse to compile a script that constructs a ProcessBuilder");
    }

    /**
     * Same restriction, reached via a method call on an existing receiver rather than a constructor call.
     */
    @Test
    public void parseClassRejectsRuntimeExec() {
        String maliciousScript = "Runtime.getRuntime().exec('id')";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(maliciousScript),
                "GroovyUtil.parseClass() must refuse to compile a script that calls Runtime.exec()");
    }

    /**
     * The import and receiver denylists are statically typed, so dynamically dispatched calls slip past
     * them: {@code 'id'.execute()} runs an OS command through a Groovy extension method on String, and
     * {@code Class.forName(...).getRuntime()...} reaches Runtime without naming it as a receiver type.
     * The expression checker must reject both.
     */
    @Test
    public void parseClassRejectsDynamicExecute() {
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("'id'.execute()"),
                "GroovyUtil.parseClass() must refuse a script that calls execute() on a String");
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("['id'].execute()"),
                "GroovyUtil.parseClass() must refuse a script that calls execute() on a List");
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("Class.forName('java.lang.Runtime')"),
                "GroovyUtil.parseClass() must refuse a script that reaches a class through Class.forName()");
    }

    /**
     * A method name assembled at runtime, or a method pointer, defers the call past the name check, so
     * both must be rejected.
     */
    @Test
    public void parseClassRejectsIndirectMethodDispatch() {
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("def m = 'exe' + 'cute'; 'id'.\"$m\"()"),
                "GroovyUtil.parseClass() must refuse a script that calls a dynamically-named method");
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("('id'.&execute)()"),
                "GroovyUtil.parseClass() must refuse a script that calls a method through a method pointer");
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("'id'.invokeMethod('exe' + 'cute', null)"),
                "GroovyUtil.parseClass() must refuse a script that dispatches a call through invokeMethod()");
    }

    /**
     * A String can be turned into a File or URL with {@code toURL()}/{@code toURI()} or an
     * {@code as File} coercion, and the GDK then reads the target through {@code text},
     * {@code getText()}, {@code readLines()} or {@code newInputStream()}. Both the conversion and
     * the read must be rejected so a {@code ${groovy:...}} expression cannot read a local file or
     * fetch a URL.
     */
    @Test
    public void parseClassRejectsFileAndUrlReads() {
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("\"file:///etc/hostname\".toURL().text"),
                "GroovyUtil.parseClass() must refuse a script that reads a URL through toURL().text");
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("('/etc/passwd' as File).text"),
                "GroovyUtil.parseClass() must refuse a script that reads a file coerced with 'as File'");
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("('/etc/passwd' as File).getText()"),
                "GroovyUtil.parseClass() must refuse a script that reads a file through getText()");
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("\"http://x/\".toURI().toURL().text"),
                "GroovyUtil.parseClass() must refuse a script that reaches a URL through toURI()/toURL()");
    }

    /**
     * Static calls on System, Files or Eval reach the environment, the filesystem or nested evaluation
     * without an instance receiver the receiver denylist could match.
     */
    @Test
    public void parseClassRejectsDangerousStaticCalls() {
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass("System.exit(0)"),
                "GroovyUtil.parseClass() must refuse a script that calls a static method on System");
        String readScript = "java.nio.file.Files.readString(java.nio.file.Path.of('/etc/hosts'))";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(readScript),
                "GroovyUtil.parseClass() must refuse a script that reads a file through Files");
    }

    /**
     * An AST-transform annotation such as {@code @ASTTest} runs arbitrary code while the script is
     * compiled, before the SecureASTCustomizer ever inspects it, so any annotation written in the
     * source must be rejected.
     */
    @Test
    public void parseClassRejectsSourceAnnotations() {
        String script = "@groovy.transform.ASTTest(value = { assert true }) def a = 1; a";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(script),
                "GroovyUtil.parseClass() must refuse a script that carries a compile-time annotation");
    }

    /**
     * The restriction must not be so broad that it breaks compiling ordinary, non-malicious scripts --
     * the shape every legitimate internal ${groovy:...} scriptlet and .groovy script location has.
     */
    @Test
    public void parseClassStillAcceptsOrdinaryScripts() {
        assertDoesNotThrow(() -> GroovyUtil.parseClass("1 + 1"),
                "GroovyUtil.parseClass() must keep compiling ordinary, non-malicious scripts");
        assertDoesNotThrow(() -> GroovyUtil.parseClass("def total = [1, 2, 3].collect { it * 2 }.sum(); total > 0 ? total : 0"),
                "GroovyUtil.parseClass() must keep compiling closures, method names and subscripts used by ordinary scripts");
        assertDoesNotThrow(() -> GroovyUtil.parseClass("def m = [a: 1]; m['a']"),
                "GroovyUtil.parseClass() must keep compiling ordinary map subscript access");
    }

    /**
     * Groovy default-imports groovy.lang.*, so {@code new GroovyShell()} carries no import statement
     * for the disallowed-imports denylist to see. The indirect import check must reject it anyway.
     * The payload is inert ({@code 1 + 1}) so the test stays harmless if the restriction regresses.
     */
    @Test
    public void parseClassRejectsGroovyShellReachedThroughDefaultImports() {
        String maliciousScript = "new GroovyShell().evaluate('1 + 1')";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(maliciousScript),
                "GroovyUtil.parseClass() must refuse to compile a script that instantiates a GroovyShell");
    }

    /**
     * Same door through groovy.util.Eval, blocked as a static-call receiver this time.
     */
    @Test
    public void parseClassRejectsEvalReachedThroughDefaultImports() {
        String maliciousScript = "Eval.me('1 + 1')";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(maliciousScript),
                "GroovyUtil.parseClass() must refuse to compile a script that calls Eval.me()");
    }

    /**
     * Fully statically-typed reflection chain: each receiver type (Class, Method) is known at compile
     * time, so the receiver denylist must catch it. Reaching Runtime by name as a string literal is
     * invisible to name-based checks; this test locks the receiver-based door. Payload stops at
     * {@code Runtime.getRuntime()} (no exec) to stay inert if the restriction regresses.
     */
    @Test
    public void parseClassRejectsStaticReflectionChain() {
        String maliciousScript = "Class.forName('java.lang.Runtime').getMethod('getRuntime').invoke(null)";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(maliciousScript),
                "GroovyUtil.parseClass() must refuse to compile a statically-typed reflection chain");
    }

    /**
     * System is not an OS-execution API but exposes properties, environment variables and exit()
     * to any sandboxed expression; it must not be reachable either.
     */
    @Test
    public void parseClassRejectsSystemAccess() {
        String maliciousScript = "System.getProperty('java.version')";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(maliciousScript),
                "GroovyUtil.parseClass() must refuse to compile a script that reads System properties");
    }

    /**
     * The eval() path uses the same customizer through SANDBOXED_COMPILER_CONFIG; the reflection
     * chain must be rejected there as well, not only on the parseClass(String) path.
     */
    @Test
    public void evalRejectsStaticReflectionChain() {
        String maliciousExpression = "Class.forName('java.lang.Runtime').getMethod('getRuntime').invoke(null)";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.eval(maliciousExpression, new HashMap<>()),
                "GroovyUtil.eval() must refuse to evaluate a statically-typed reflection chain");
    }

    /**
     * The hardening must not break ordinary condition evaluation on the eval() path.
     */
    @Test
    public void evalStillEvaluatesOrdinaryExpressions() {
        assertEquals(2, GroovyUtil.eval("1 + 1", new HashMap<>()),
                "GroovyUtil.eval() must keep evaluating ordinary, non-malicious expressions");
    }

    /**
     * KNOWN BYPASS, deliberately disabled: when intermediate results are stored in {@code def}
     * variables, every receiver becomes dynamically typed (Object) and the compile-time receiver
     * checks no longer apply. This chain still compiles today. It is kept here as an executable
     * specification of the residual gap: enable it once a runtime-intercepting sandbox or
     * {@code @CompileStatic} is in place. Payload stops at {@code Runtime.getRuntime()} (no exec).
     */
    @Disabled("Known bypass: dynamically-typed (def) receivers escape the compile-time receiver checks")
    @Test
    public void parseClassRejectsReflectionChainThroughDynamicVariables() {
        String maliciousScript = "def c = 'x'.getClass(); "
                + "def runtimeClass = c.forName('java.lang.Runtime'); "
                + "def getRuntime = runtimeClass.getMethod('getRuntime'); "
                + "getRuntime.invoke(null)";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(maliciousScript),
                "GroovyUtil.parseClass() must refuse to compile a reflection chain through def variables");
    }

    /**
     * KNOWN BYPASS, deliberately disabled: the reflection chain published in the Prismiq Security
     * hardening report, which locates methods by comparing name strings inside a closure. The
     * closure and the {@code def} variables make every receiver dynamic, so no compile-time
     * denylist or allowlist on receiver types can catch it. Payload stops before any exec call.
     */
    @Disabled("Known bypass: method lookup by name comparison inside a closure escapes compile-time checks")
    @Test
    public void parseClassRejectsReportReflectionChain() {
        String maliciousScript = "def c = ''.getClass().getClass(); "
                + "def forName = c.methods.find { it.name == 'forName' && it.parameterTypes.length == 1 }; "
                + "def runtimeClass = forName.invoke(null, 'java.lang.Runtime'); "
                + "def getRuntime = runtimeClass.methods.find { it.name == 'getRuntime' }; "
                + "getRuntime.invoke(null)";
        assertThrows(CompilationFailedException.class, () -> GroovyUtil.parseClass(maliciousScript),
                "GroovyUtil.parseClass() must refuse to compile the report's reflection chain");
    }

    /**
     * The exemption list must leave the denylist untouched when the property is empty or blank.
     */
    @Test
    @SuppressWarnings("rawtypes")
    public void removeExemptedReceiversKeepsDenylistWhenPropertyIsEmpty() {
        List<Class> receivers = new ArrayList<>(Arrays.asList(Runtime.class, System.class, Class.class));
        GroovyUtil.removeExemptedReceivers(receivers, GroovyUtil.parseExemptedNames(""));
        GroovyUtil.removeExemptedReceivers(receivers, GroovyUtil.parseExemptedNames("   "));
        assertEquals(3, receivers.size());
    }

    /**
     * Only the exact class names listed in the property are removed; surrounding whitespace is tolerated.
     */
    @Test
    @SuppressWarnings("rawtypes")
    public void removeExemptedReceiversRemovesOnlyListedClasses() {
        List<Class> receivers = new ArrayList<>(Arrays.asList(Runtime.class, System.class, Class.class));
        GroovyUtil.removeExemptedReceivers(receivers, GroovyUtil.parseExemptedNames(" java.lang.System ,java.lang.Class "));
        assertEquals(List.of(Runtime.class), receivers);
    }

    /**
     * Unknown class names are ignored: a typo must neither widen the sandbox nor break startup.
     */
    @Test
    @SuppressWarnings("rawtypes")
    public void removeExemptedReceiversIgnoresUnknownNames() {
        List<Class> receivers = new ArrayList<>(Arrays.asList(Runtime.class, System.class));
        GroovyUtil.removeExemptedReceivers(receivers, GroovyUtil.parseExemptedNames("com.example.DoesNotExist"));
        assertEquals(2, receivers.size());
    }

    /**
     * End-to-end: with java.lang.System exempted through the property, a freshly built customizer must
     * let System.getProperty compile again while non-exempted receivers stay blocked. Payloads are
     * inert (no exec) so the test stays harmless if the mechanism regresses.
     * <p>The property is overridden in memory only, and restored afterwards. GroovyUtil class
     * initialization is forced before the override so the shared class loaders built in the static
     * initializer always see the default (empty) exemption list, whatever the test order.
     */
    @Test
    public void allowedReceiversPropertyExemptsListedClasses() {
        GroovyUtil.getBinding(new HashMap<>());
        UtilProperties.setPropertyValueInMemory("security", "allowedGroovySandboxReceivers", "java.lang.System");
        try {
            CompilerConfiguration conf = new CompilerConfiguration();
            conf.addCompilationCustomizers(GroovyUtil.buildSecureAstCustomizer());
            GroovyShell shell = new GroovyShell(GroovyUtilTests.class.getClassLoader(), new Binding(), conf);
            assertDoesNotThrow(() -> shell.evaluate("System.getProperty('java.version')"),
                    "An exempted receiver must compile again");
            GroovyShell otherShell = new GroovyShell(GroovyUtilTests.class.getClassLoader(), new Binding(), conf);
            assertThrows(CompilationFailedException.class, () -> otherShell.evaluate("Runtime.getRuntime()"),
                    "Non-exempted receivers must stay blocked");
        } finally {
            UtilProperties.setPropertyValueInMemory("security", "allowedGroovySandboxReceivers", "");
        }
    }
}
