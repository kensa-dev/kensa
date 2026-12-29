package dev.kensa.util

import dev.kensa.RenderedValueWithHint
import dev.kensa.RenderingDirective
import dev.kensa.RenderingDirectives
import dev.kensa.Sources
import dev.kensa.fixture.Fixture
import dev.kensa.fixture.FixtureDelegate
import java.lang.System.err
import java.lang.reflect.AnnotatedElement
import java.util.concurrent.atomic.AtomicBoolean
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.function.Supplier
import kotlin.reflect.KClass
import kotlin.reflect.KProperty
import kotlin.reflect.KProperty1
import kotlin.reflect.KTypeProjection
import kotlin.reflect.full.*
import kotlin.reflect.jvm.*

typealias ReflectPredicate<T> = (T) -> Boolean

internal val Class<*>.isKotlinClass get() = declaredAnnotations.any { it.annotationClass.qualifiedName == "kotlin.Metadata" }
internal val KClass<*>.isKotlinClass get() = java.isKotlinClass
internal val Class<*>.isKotlinObject get() = isKotlinClass && kotlin.objectInstance != null
internal val KClass<*>.isKotlinObject get() = isKotlinClass && objectInstance != null

val Method.normalisedPlatformName: String get() = takeIf { declaringClass.isKotlinClass }?.kotlinFunction?.name ?: name

internal fun Method.derivedTestName(protectedPhrases: Collection<String>): String =
    takeIf { declaringClass.isKotlinClass }
        ?.kotlinFunction
        ?.name
        ?.let { if (it.requiresBackTicks()) it else it.unCamel(protectedPhrases) }
        ?: name.unCamel(protectedPhrases)

private fun String.requiresBackTicks(): Boolean = isEmpty() || !this[0].isJavaIdentifierStart() || !all { it.isJavaIdentifierPart() }

internal fun KProperty<*>.isPublic(): Boolean = visibility == null || visibility.toString() == "PUBLIC"
internal fun Field.isStatic(): Boolean = Modifier.isStatic(modifiers)
internal fun Field.isPublicStatic(): Boolean = Modifier.isStatic(modifiers) && Modifier.isPublic(modifiers)
internal inline fun <reified T> Field.hasType(): Boolean = T::class.java.isAssignableFrom(this.type)

internal inline fun <reified T> KProperty1<*, *>.hasType(): Boolean {
    val type = T::class.createType(arguments = listOf(KTypeProjection.STAR))
    return returnType.isSubtypeOf(type)
}

internal fun <T> ReflectPredicate<T>.and(other: ReflectPredicate<T>): ReflectPredicate<T> = { it: T -> invoke(it) && other.invoke(it) }

private val allTheMethods: ReflectPredicate<Method> = { true }
private fun notDeclaredIn(clazz: Class<*>): ReflectPredicate<Method> = { it.declaringClass != clazz }
private fun named(name: String): ReflectPredicate<Method> = { it.name == name || it.kotlinFunction?.name == name }
private fun withParameterTypes(types: Array<out Class<*>>): ReflectPredicate<Method> = { it.parameterTypes.contentEquals(types) }
private fun noParameters(): ReflectPredicate<Method> = { it.parameters.isEmpty() }
private val allTheFields: ReflectPredicate<Field> = { true }
private fun withFieldName(name: String): ReflectPredicate<Field> = { it.name == name }
private fun withName(name: String): (KProperty1<out Any?, Any?>) -> Boolean = { it.name == name }

private fun shouldStop(): (Class<*>) -> Boolean = { clazz ->
    clazz == Any::class.java ||
        clazz.name.startsWith("java.") ||
        clazz.name.startsWith("javax.") ||
        clazz.name.startsWith("kotlin.") ||
        clazz.name.startsWith("dev.kensa.") && !clazz.name.startsWith("dev.kensa.example.")
}

internal fun Class<*>.findAllRelatedClasses(sourceCode: SourceCode): Set<Class<*>> =
    mutableSetOf<Class<*>>().also { classes ->

        fun collect(clazz: Class<*>) {
            if (clazz in classes) return
            if (shouldStop()(clazz) || !sourceCode.existsFor(clazz)) return

            classes += clazz
            clazz.findAnnotation<Sources>()?.value?.forEach { collect(it.java) }
            clazz.interfaces.forEach { collect(it) }
            clazz.superclass?.also { collect(it) }
        }

        collect(this)
    }

internal fun Class<*>.findAllRenderingDirectives(): RenderingDirectives =
    RenderingDirectives(
        findAllAnnotations<RenderedValueWithHint>().associate {
            it.type to RenderingDirective(it.valueStrategy, it.valueParam, it.hintStrategy, it.hintParam)
        }
    )

internal fun Method.actualDeclaringClass(): Class<*> {

    fun Method.findMatchingMethodsInHierarchy() = declaringClass.findMethodsInHierarchy(named(name).and(notDeclaredIn(declaringClass))).firstOrNull()

    return findMatchingMethodsInHierarchy()?.declaringClass ?: declaringClass
}

private val contextParameterWarningLogged = AtomicBoolean(false)

@OptIn(ExperimentalContextParameters::class)
internal fun Method.findSyntheticKotlinReceivers(): List<Pair<String, String>> =
    kotlinFunction?.let { fn ->
        buildList {
            try {
                fn.contextParameters.forEachIndexed { idx, p ->
                    val t = (p.type.classifier as? KClass<*>)?.java?.name ?: "java.lang.Object"
                    add("context$${idx + 1}" to t)
                }
            } catch (_: NoSuchMethodError) {
                if (contextParameterWarningLogged.compareAndSet(false, true)) {
                    err.println(
                        "Kensa: kotlin-reflect 2.2+ is required for context parameter support but " +
                        "an older version is on the runtime classpath. " +
                        "Add 'resolutionStrategy.force(\"org.jetbrains.kotlin:kotlin-reflect:<your-kotlin-version>\")' " +
                        "to your build to fix this."
                    )
                }
            }
            fn.extensionReceiverParameter?.let { p ->
                val t = (p.type.classifier as? KClass<*>)?.java?.name ?: "java.lang.Object"
                add("receiver" to t)
            }
        }
    } ?: emptyList()

@Suppress("UNCHECKED_CAST")
internal fun <T> Any.invokeMethod(name: String): T? {

    this::class.java.findKotlinPropertiesInHierarchy(withName(name)).firstOrNull()?.let { property ->
        property.isAccessible = true
        return property.getter.call(this) as T?
    }

    this::class.java.findMethodsInHierarchy(named(name).and(noParameters())).firstOrNull()?.let { method ->
        method.isAccessible = true
        return method.invoke(this) as T?
    }

    throw IllegalArgumentException("No method or property [$name] found in class [${this::class}]")
}

internal fun Class<*>.findLocalOrSourcesMethods(name: String, vararg paramTypes: Class<*>) =
    findMethodOrNull(name, paramTypes) ?: findSourcesMethods(name, paramTypes) ?: throw IllegalArgumentException("No method [$name] found in class [${this}] or any sources class")

private fun Class<*>.findSourcesMethods(name: String, paramTypes: Array<out Class<*>>) =
    findAnnotation<Sources>()?.value
        ?.map { it.java }
        ?.firstNotNullOfOrNull {
            it.findMethodOrNull(name, paramTypes)
        }

private fun Class<*>.findMethodOrNull(name: String, paramTypes: Array<out Class<*>>): Method? =
    findMethodsInHierarchy(named(name).and(withParameterTypes(paramTypes))).firstOrNull()

internal fun Class<*>.findMethod(name: String, vararg paramTypes: Class<*>) =
    findMethodOrNull(name, paramTypes) ?: throw IllegalArgumentException("No method [$name] found in class [${this}]")

internal fun String.toClassOrNull(): Class<*>? = try {
    Class.forName(this)
} catch (e: Throwable) {
    null
}

internal fun String.toClassOrMaybeNested(): Class<*>? {
    toClassOrNull()?.let { return it }

    var attempt = this
    while (attempt.contains('.')) {
        attempt = attempt.replaceLastOccurrence('.', '$')
        attempt.toClassOrNull()?.let { return it }
    }
    return null
}

private fun String.replaceLastOccurrence(oldChar: Char, newChar: Char): String {
    val index = lastIndexOf(oldChar)
    return if (index == -1) this else StringBuilder(this).apply { setCharAt(index, newChar) }.toString()
}

internal fun Class<*>.findRequiredField(name: String) = this.findField(withFieldName(name)) ?: throw IllegalArgumentException("Did not find field [$name] in class [$simpleName]")

internal fun Any.fieldValue(name: String): Any? = this::class.java.findRequiredField(name).valueOfIn(this)

internal val Class<*>.allMethods get() = findMethodsInHierarchy(allTheMethods)
internal val Class<*>.allProperties: Set<KProperty<*>> get() = kotlin.allProperties
internal val KClass<*>.allProperties: Set<KProperty<*>> get() = memberProperties.toSet() + findStaticPropertiesInHierarchy()
internal val Class<*>.allFields get() = findFieldsInHierarchy(allTheFields)

@Suppress("UNCHECKED_CAST")
private fun Field.valueOfIn(target: Any): Any? = run {
    takeUnless { isStatic() }?.run {
        (kotlinProperty?.run {
            valueOfKotlinPropertyIn(target)
        } ?: valueOfJavaFieldIn(target))
    } ?: valueOfJavaStaticField()
}

internal fun KProperty<*>.valueOfKotlinPropertyIn(target: Any): Any? = run {
    javaField?.takeIf { it.isStatic() }?.run {
        valueOfJavaStaticField()
    } ?: run {
        isAccessible = true
        // A getter in a companion block is static: it takes no receiver.
        (if (getter.parameters.isEmpty()) getter.call() else getter.call(target))?.realValue(name)
    }
}

internal inline fun <reified T> Field.valueOfJavaStaticField(): T? = run {
    isAccessible = true
    get(null) as? T
}

private fun Field.valueOfJavaFieldIn(target: Any) = run {
    isAccessible = true
    get(target)?.realValue(name)
}

private fun Any.realValue(member: String): Any? =
    try {
        when (this) {
            is Function0<*> -> this()
            is Supplier<*> -> this.get()
            else -> this
        }
    } catch (e: Exception) {
        reportMemberFailure(member, e)
        throw e
    }

/**
 * Reports a failure thrown by the member itself, which reflection delivers wrapped in an
 * [InvocationTargetException]. Anything else is Kensa failing to reach the member and is not reported.
 */
internal fun reportIfThrownByMember(member: String, e: Exception) {
    if (e !is InvocationTargetException) return
    var thrown: Throwable = e
    while (thrown is InvocationTargetException) thrown = thrown.targetException ?: break
    reportMemberFailure(member, thrown)
}

// An unset `lateinit` is not reported: every highlighted property is resolved for every test, so a test that
// failed early leaves the later ones unset, and an output that was never captured likewise renders null.
private fun reportMemberFailure(member: String, thrown: Throwable) {
    if (thrown !is UninitializedPropertyAccessException) MemberFailures.report(member, thrown)
}

fun Class<*>.findTestMethods(predicate: ReflectPredicate<Method>) = findMethodsInHierarchy(predicate)

/**
 * Searches for an annotation across the Kotlin property, its backing field, and its getter.
 * Because of our updated AnnotatedElement.findAnnotation(), this is now hierarchy-aware
 * if the property is actually a Class reference.
 */
internal inline fun <reified T : Annotation> KProperty<*>.findKotlinOrJavaAnnotation(): T? = findAllKotlinOrJavaAnnotations<T>().firstOrNull()

/**
 * Checks if the annotation exists in any of the property's related elements.
 */
internal inline fun <reified T : Annotation> KProperty<*>.hasKotlinOrJavaAnnotation(): Boolean = findAllKotlinOrJavaAnnotations<T>().isNotEmpty()

/**
 * Returns all instances of a repeatable annotation across all property-related elements.
 */
internal inline fun <reified T : Annotation> KProperty<*>.findAllKotlinOrJavaAnnotations(): Set<T> =
    buildSet {
        addAll(findAnnotations<T>())
        javaField?.also { addAll(it.findAllAnnotations<T>()) }
        javaGetter?.also { addAll(it.findAllAnnotations<T>()) }
    }

inline fun <reified T : Annotation> AnnotatedElement.hasAnnotation() = findAnnotation<T>() != null
inline fun <reified T : Annotation> AnnotatedElement.findAnnotation(): T? =
    when (this) {
        is Class<*> -> findAnnotationInHierarchy(T::class.java)
        is Method -> {
            annotations.filterIsInstance<T>().firstOrNull()
                ?: getAnnotation(T::class.java)
                ?: kotlinFunction?.annotations?.filterIsInstance<T>()?.firstOrNull()
                ?: declaringClass.kotlin.memberProperties
                    .find { it.javaGetter == this }
                    ?.annotations?.filterIsInstance<T>()?.firstOrNull()
        }

        is Field -> {
            annotations.filterIsInstance<T>().firstOrNull()
                ?: getAnnotation(T::class.java)
                ?: kotlinProperty?.annotations?.filterIsInstance<T>()?.firstOrNull()
        }

        else -> annotations.filterIsInstance<T>().firstOrNull() ?: getAnnotation(T::class.java)
    }

internal inline fun <reified T : Annotation> AnnotatedElement.findAllAnnotations(): Set<T> =
    if (this is Class<*>) {
        findAllAnnotationsInHierarchy<T>()
    } else {
        getAnnotationsByType(T::class.java).toSet()
    }

internal inline fun <reified T : Annotation> Class<*>.findAnnotationInHierarchy(): T? =
    findAnnotationInHierarchy(T::class.java)

/**
 * Returns all annotations of a specific type in the hierarchy (useful for @Repeatable).
 */
internal inline fun <reified T : Annotation> Class<*>.findAllAnnotationsInHierarchy(): Set<T> =
    findAllAnnotationsInHierarchy(T::class.java)

/**
 * Searches for an annotation on this class, its superclasses, and its interfaces.
 */
@PublishedApi
internal fun <T : Annotation> Class<*>.findAnnotationInHierarchy(annotationClass: Class<T>): T? {
    getAnnotation(annotationClass)?.let { return it }

    for (i in interfaces) {
        i.findAnnotationInHierarchy(annotationClass)?.let { return it }
    }

    return superclass?.findAnnotationInHierarchy(annotationClass)
}

internal fun <T : Annotation> Class<*>.findAllAnnotationsInHierarchy(annotationClass: Class<T>): Set<T> =
    buildSet {
        addAll(getAnnotationsByType(annotationClass))

        for (i in interfaces) {
            addAll(i.findAllAnnotationsInHierarchy(annotationClass))
        }

        superclass?.let {
            addAll(it.findAllAnnotationsInHierarchy(annotationClass))
        }
    }

private fun Class<*>?.findField(predicate: ReflectPredicate<Field>): Field? =
    this?.takeUnless(shouldStop())?.run {
        declaredFields.singleOrNull { predicate.invoke(it) }
            ?: superclass.findField(predicate)
    }

private fun Class<*>.findKotlinPropertiesInHierarchy(predicate: (KProperty1<out Any?, Any?>) -> Boolean): Set<KProperty1<out Any?, Any?>> {
    val results = mutableSetOf<KProperty1<out Any?, Any?>>()

    fun Class<*>.traverseClassHierarchy() {
        takeUnless(shouldStop())?.apply {
            if (isKotlinClass) kotlin.declaredMemberProperties.filter { it.javaField?.isSynthetic != true }.filterTo(results, predicate)
            superclass.findKotlinPropertiesInHierarchy(predicate)
        }
    }

    traverseClassHierarchy()

    return results
}

private fun Class<*>.findFieldsInHierarchy(predicate: ReflectPredicate<Field>): Set<Field> {
    val results = mutableSetOf<Field>()

    fun Class<*>.traverseClassHierarchy() {
        takeUnless(shouldStop())?.apply {
            results.addAll(declaredFields.filter { predicate.invoke(it) })
            superclass?.traverseClassHierarchy()
        }
    }

    traverseClassHierarchy()

    return results
}

private fun Class<*>.findMethodsInHierarchy(predicate: ReflectPredicate<Method>): Set<Method> {
    val results = mutableSetOf<Method>()

    fun Class<*>.traverseClassHierarchy() {
        takeUnless(shouldStop())?.apply {
            declaredMethods.filter { !it.isSynthetic && !it.isBridge }.filterTo(results, predicate)
            superclass?.traverseClassHierarchy()
            interfaces.forEach { it.traverseClassHierarchy() }
        }
    }

    traverseClassHierarchy()

    return results
}

private fun KClass<*>.findStaticPropertiesInHierarchy(): Set<KProperty<*>> {
    val results = mutableSetOf<KProperty<*>>()

    fun KClass<*>.traverseClassHierarchy() {
        takeUnless { it == Any::class }?.apply {
            results.addAll(staticProperties)
            superclasses.forEach(KClass<*>::traverseClassHierarchy)
        }
    }

    traverseClassHierarchy()

    return results
}

private val typeArguments = Regex("""<[^(]+>""")

/**
 * Resolves a dot-separated path on the given object.
 */
internal fun resolvePath(startingValue: Any, path: String?): Any? {
    if (path.isNullOrEmpty()) {
        return startingValue
    }

    val segments = path.split(".")
    var currentValue: Any? = startingValue

    for (segment in segments) {
        val cleanSegment = segment.removeSuffix("?").removeSuffix("!!").replace(typeArguments, "")
        currentValue = currentValue?.let { resolveSegmentValue(it, cleanSegment) } ?: return null
    }

    return currentValue
}

internal fun fixtureFor(startingValue: Any, path: String?): Fixture<*>? {
    if (path.isNullOrEmpty()) return null
    val segments = path.split(".").map { it.removeSuffix("?").removeSuffix("!!").replace(typeArguments, "") }
    if (segments.any { it.endsWith("()") }) return null

    var target: Any = startingValue
    for (segment in segments.dropLast(1)) {
        target = target.resolveNonDelegatedSegmentValue(segment) ?: return null
    }
    val terminal = segments.last()
    val property = target::class.memberProperties.find { it.name == terminal } ?: return null
    val delegateField = property.javaField?.takeIf { it.name.endsWith("\$delegate") } ?: return null
    return (delegateField.apply { isAccessible = true }.get(target) as? FixtureDelegate<*>)?.fixture
}

/**
 * Resolves a non-terminal path segment without invoking a delegated property's getter. A `$delegate`-backed
 * segment here means the path continues past a delegate, which is by definition not the terminal delegated
 * property [fixtureFor] probes for, so this bails out (returning null) rather than calling the getter. Real value
 * resolution (via `resolvePath`) does invoke intermediate delegate getters when it walks this same segment; the
 * point of bailing out here is only that the probe never adds a delegate-getter invocation of its own on top of
 * that resolution.
 */
private fun Any.resolveNonDelegatedSegmentValue(segment: String): Any? =
    try {
        val property = this::class.memberProperties.find { it.name == segment } ?: return null
        val field = property.javaField
        if (field != null && field.name.endsWith("\$delegate")) {
            null
        } else {
            field?.apply { isAccessible = true }?.get(this)
                ?: property.javaGetter?.apply { isAccessible = true }?.invoke(this)
        }
    } catch (e: Exception) {
        err.println("Accessor threw an exception: "); e.printStackTrace(err); null
    }

private val extensionFacadeClasses: List<Class<*>> = listOf(
    "kotlin.text.StringsKt",
    "kotlin.collections.CollectionsKt",
    "kotlin.collections.MapsKt",
    "kotlin.collections.ArraysKt",
).mapNotNull { runCatching { Class.forName(it) }.getOrNull() }

/**
 * Resolves a single path segment on the given object.
 * The segment can represent a property or method.
 */
private fun resolveSegmentValue(target: Any, segment: String): Any? =
    try {
        if (segment.endsWith("()")) {
            val methodName = segment.removeSuffix("()")
            val member = target::class.java.methods.find { it.name == methodName && it.parameterCount == 0 }
            if (member != null) {
                member.apply { isAccessible = true }.invoke(target)
            } else {
                val extension = extensionFacadeClasses.firstNotNullOfOrNull { facade ->
                    generateSequence<Class<*>>(facade) { it.superclass }
                        .flatMap { it.declaredMethods.asSequence() }
                        .find { Modifier.isStatic(it.modifiers) && it.name == methodName && it.parameterCount == 1 && it.parameterTypes[0].isAssignableFrom(target.javaClass) }
                } ?: throw NoSuchMethodException("Method $methodName not found on ${target::class.java.name}")
                extension.apply { isAccessible = true }.invoke(null, target)
            }
        } else {
            val property = target::class.memberProperties.find { it.name == segment }
                ?: throw NoSuchFieldException("Property $segment not found on ${target::class.java.name}")
            val field = property.javaField
            if (field != null && field.name.endsWith("\$delegate")) {
                property.getter.apply { isAccessible = true }.call(target)
            } else {
                field?.apply { isAccessible = true }?.get(target)
                    ?: property.javaGetter?.apply { isAccessible = true }?.invoke(target)
            }
        }
    } catch (e: Exception) {
        err.println("Accessor threw an exception: "); e.printStackTrace(err)
        reportIfThrownByMember(segment.removeSuffix("()"), e)
        null
    }

// Kotlin 2.5 reflection reports no interfaces for a lambda's class. Only lambdas use the Java check: it also matches
// JDK supertypes Kotlin doesn't report, such as Constable for a String, which would change the renderer picked.
internal fun KClass<*>.isSuperclassOfOrLambdaType(other: KClass<*>): Boolean =
    isSuperclassOf(other) || (other.java.isSynthetic && java.isAssignableFrom(other.java))
