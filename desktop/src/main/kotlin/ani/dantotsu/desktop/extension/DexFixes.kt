package ani.dantotsu.desktop.extension

import com.googlecode.d2j.DexConstants
import com.googlecode.d2j.Method
import com.googlecode.d2j.dex.writer.DexFileWriter
import com.googlecode.d2j.node.DexCodeNode
import com.googlecode.d2j.node.DexFileNode
import com.googlecode.d2j.node.DexMethodNode
import com.googlecode.d2j.node.insn.MethodStmtNode
import com.googlecode.d2j.node.insn.Stmt0RNode
import com.googlecode.d2j.node.insn.TypeStmtNode
import com.googlecode.d2j.reader.DexFileReader
import com.googlecode.d2j.reader.Op

/**
 * R8 deletes constructors that only call super(), and rewrites
 *     new-instance v0, LFoo;   invoke-direct {v0}, LFoo;-><init>()V
 * into
 *     new-instance v0, LFoo;   invoke-direct {v0}, LSuper;-><init>()V
 * ART accepts that; the JVM verifier doesn't, and dex2jar "repairs" it by turning the object into
 * a plain Super, which then fails verification wherever a Foo is expected (VerifyError).
 *
 * Fix it in the dex before conversion: point such calls back at Foo, and give Foo a forwarding
 * constructor with the same signature.
 */
object DexFixes {
    class Result(val dex: ByteArray, val rewrittenCalls: Int, val addedConstructors: List<String>)

    fun restoreElidedConstructors(dex: ByteArray): Result {
        val file = DexFileNode()
        DexFileReader(dex).accept(file, 0)
        val classes = file.clzs.associateBy { it.className }

        val needed = mutableMapOf<Pair<String, String>, Method>() // (class, desc) -> super <init>
        var rewritten = 0

        for (clz in file.clzs) for (m in clz.methods.orEmpty()) {
            val code = m.codeNode ?: continue
            val pendingType = HashMap<Int, String>() // register -> type from new-instance
            code.stmts.forEachIndexed { i, stmt ->
                if (stmt is TypeStmtNode && stmt.op == Op.NEW_INSTANCE) {
                    pendingType[stmt.a] = stmt.type
                } else if (stmt is MethodStmtNode &&
                    (stmt.op == Op.INVOKE_DIRECT || stmt.op == Op.INVOKE_DIRECT_RANGE) &&
                    stmt.method.name == "<init>"
                ) {
                    val created = pendingType.remove(stmt.args.first()) ?: return@forEachIndexed
                    val owner = stmt.method.owner
                    if (created == owner || created !in classes) return@forEachIndexed
                    val target = Method(created, "<init>", stmt.method.parameterTypes, "V")
                    code.stmts[i] = MethodStmtNode(stmt.op, stmt.args, target).also { it.index = stmt.index }
                    needed.getOrPut(created to stmt.method.desc) { stmt.method }
                    rewritten++
                }
            }
        }

        // R8 can skip several levels (`new C` + Object.<init> while C extends B extends Object), but
        // the JVM only lets a constructor call its *direct* superclass, so rebuild the whole chain:
        // each class in this dex up to the real target gets `<init>(args) { super(args) }`.
        val added = mutableListOf<String>()
        fun ensureConstructor(className: String, target: Method) {
            if (className == target.owner) return
            val clz = classes[className] ?: return // library class: it has its own constructors
            val params = target.parameterTypes
            val desc = Method(className, "<init>", params, "V").desc
            if (clz.methods.orEmpty().any { it.method.name == "<init>" && it.method.desc == desc }) return
            val superInit = Method(clz.superClass, "<init>", params, "V")
            if (clz.methods == null) clz.methods = ArrayList()
            clz.methods.add(forwardingConstructor(className, superInit))
            added += "$className$desc → ${clz.superClass}"
            ensureConstructor(clz.superClass, target)
        }
        for ((key, superInit) in needed) ensureConstructor(key.first, superInit)

        if (rewritten == 0) return Result(dex, 0, emptyList())
        val writer = DexFileWriter()
        file.accept(writer)
        return Result(writer.toByteArray(), rewritten, added)
    }

    /** `public <init>(args) { super(args); }` */
    private fun forwardingConstructor(className: String, superInit: Method): DexMethodNode {
        val params = superInit.parameterTypes
        val paramRegs = params.sumOf { if (it == "J" || it == "D") 2 else 1 }
        val total = 1 + paramRegs // `this` sits in the first incoming register
        val node = DexMethodNode(
            DexConstants.ACC_PUBLIC or DexConstants.ACC_CONSTRUCTOR,
            Method(className, "<init>", params, "V"),
        )
        node.codeNode = DexCodeNode().apply {
            totalRegister = total
            val args = IntArray(total) { it }
            val op = if (total <= 5) Op.INVOKE_DIRECT else Op.INVOKE_DIRECT_RANGE
            stmts.add(MethodStmtNode(op, args, superInit))
            stmts.add(Stmt0RNode(Op.RETURN_VOID))
        }
        return node
    }
}
