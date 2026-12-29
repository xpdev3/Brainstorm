"""A tiny Dalvik interpreter: enough to run brainstorm.tilt.Theme's bytecode.

The point is verification, not a general-purpose VM: the dex that goes into the APK has to
produce bit-identical colours to the Java reference, and the only way to show that without a
phone is to execute the dex on the desktop. Every opcode Theme uses is implemented below.
"""

import logging
import math
import struct

logging.disable(logging.CRITICAL)
try:  # androguard logs every map_item through loguru; the interpreter's output is the point
    from loguru import logger
    logger.remove()
except Exception:
    pass

from androguard.core.dex import DEX  # noqa: E402


TRACE = False


def as_double(x):
    """Registers are untyped: a wide const holds the raw 64-bit pattern, a double holds a float."""
    if isinstance(x, float):
        return x
    if isinstance(x, int):
        return struct.unpack("<d", struct.pack("<Q", x & 0xFFFFFFFFFFFFFFFF))[0]
    raise TypeError("not a double: %r" % (x,))


def i32(x):
    return ((x + 0x80000000) & 0xFFFFFFFF) - 0x80000000


def i16(x):
    x &= 0xFFFF
    return x - 0x10000 if x & 0x8000 else x


def i8(x):
    x &= 0xFF
    return x - 0x100 if x & 0x80 else x


def jdiv(a, b):
    if b == 0:
        raise ZeroDivisionError("div-int by zero")
    q = abs(a) // abs(b)
    return i32(q if (a < 0) == (b < 0) else -q)


def jrem(a, b):
    return i32(a - b * jdiv(a, b))


def jround(x):
    if x != x:
        return 0
    if x > 2 ** 62:
        return 2 ** 63 - 1
    if x < -(2 ** 62):
        return -2 ** 63
    return int(math.floor(x + 0.5))


class Obj:
    def __init__(self, cls=None):
        self.cls = cls
        self.fields = {}
        self.data = {}
        self.arr = None


class Frame:
    def __init__(self, regs):
        self.regs = regs
        self.result = None


class Dvm:
    def __init__(self, dex_bytes):
        self.dex = DEX(dex_bytes)
        self.statics = {}
        self.classes = {c.get_name(): c for c in self.dex.get_classes()}
        self.methods_by_idx = {}
        self.fields_by_idx = {}
        for c in self.dex.get_classes():
            for m in c.get_methods():
                self.methods_by_idx[m.get_method_idx()] = m
            for f in c.get_fields():
                idx = f.get_field_idx() if hasattr(f, "get_field_idx") else f.field_idx
                self.fields_by_idx[idx] = f

    def method_ref(self, idx):
        cls, name, proto = self.dex.get_cm_method(idx)
        params, ret = proto[0].replace(" ", ""), proto[1]
        desc = params + ret
        return cls, name, desc

    def field_ref(self, idx):
        cls, typ, name = self.dex.get_cm_field(idx)
        return cls, name, typ

    def method(self, cls, name, desc):
        for m in self.classes[cls].get_methods():
            if m.get_name() == name and m.get_descriptor().replace(" ", "") == desc:
                return m
        raise KeyError("%s->%s%s" % (cls, name, desc))

    def get_static(self, key):
        return self.statics.get(key)

    # -- built-ins ------------------------------------------------------------
    def call(self, cls, name, desc, args, this=None):
        if cls == "Ljava/lang/Math;":
            if name == "cos":
                return math.cos(as_double(args[0]))
            if name == "round":
                return jround(as_double(args[0]))
            raise NotImplementedError("Math." + name)
        if cls == "Ljava/lang/Object;" and name == "<init>":
            return None
        if cls == "Ljava/lang/String;" and name == "toLowerCase":
            return this.lower()
        if cls == "Ljava/util/HashMap;":
            store = this.data if isinstance(this, Obj) else this
            if name == "<init>":
                return this
            if name == "put":
                store[args[0]] = args[1]
                return args[1]
            if name == "get":
                return store.get(args[0])
            if name == "size":
                return len(store)
            if name == "keySet":
                return list(store.keys())
            raise NotImplementedError("HashMap." + name)
        if cls == "Ljava/util/Set;" and name == "toArray":
            out = args[0]
            out.arr = list(this)
            return out
        full = [this] + list(args) if this is not None else list(args)
        return self.invoke(cls, name, desc, full)

    def invoke(self, cls, name, desc, args):
        m = self.method(cls, name, desc)
        regs = [None] * m.get_code().get_registers_size()
        for k, value in enumerate(args):
            regs[len(regs) - len(args) + k] = value
        fr = Frame(regs)
        self.run(m, fr)
        return fr.result

    # -- execution ------------------------------------------------------------
    def run(self, m, fr):
        insns = list(m.get_instructions())
        addrs = []
        cursor = 0
        for ins in insns:
            addrs.append(cursor)
            cursor += ins.get_length()
        index = {addr: k for k, addr in enumerate(addrs)}
        R = fr.regs
        pc = 0
        while pc < len(insns):
            ins = insns[pc]
            op = ins.get_name()
            nxt = pc + 1

            if op in ("const/4", "const/16", "const"):
                if op == "const/4":
                    R[ins.A] = i32(i8(ins.B)) if False else i32(ins.B)
                elif op == "const/16":
                    R[ins.AA] = i32(i16(ins.BBBB))
                else:
                    R[ins.AA] = i32(ins.BBBBBBBB)
            elif op == "const-string":
                R[ins.AA] = ins.get_string()
            elif op == "const-wide/16":
                R[ins.AA] = i16(ins.BBBB)
                R[ins.AA + 1] = None
            elif op == "const-wide/32":
                R[ins.AA] = ins.BBBBBBBB
                R[ins.AA + 1] = None
            elif op in ("const-wide", "const-wide/high16"):
                R[ins.AA] = ins.BBBB if op == "const-wide/high16" else self.wide_literal(ins)
                R[ins.AA + 1] = None
            elif op == "new-instance":
                R[ins.AA] = Obj(ins.get_type() if hasattr(ins, "get_type") else None)
            elif op == "new-array":
                o = Obj(ins.get_type() if hasattr(ins, "get_type") else None)
                o.arr = [None] * R[ins.B]
                R[ins.A] = o
            elif op == "sget-object":
                cls, name, typ = self.field_ref(ins.BBBB)
                R[ins.AA] = self.get_static((cls, name, typ))
            elif op == "sput-object":
                cls, name, typ = self.field_ref(ins.BBBB)
                self.statics[(cls, name, typ)] = R[ins.AA]
            elif op == "iget" or op == "iget-object" or op == "iget-boolean":
                fcls, fname, ftyp = self.field_ref(ins.CCCC)
                R[ins.A] = R[ins.B].fields[fname]
            elif op in ("iput", "iput-object", "iput-boolean"):
                fcls, fname, ftyp = self.field_ref(ins.CCCC)
                R[ins.B].fields[fname] = R[ins.A]
            elif op == "check-cast":
                pass
            elif op in ("move-object", "move-object/16", "move", "move/16"):
                R[ins.A] = R[ins.B]
            elif op in ("move-object/from16", "move/from16", "move-wide/from16"):
                R[ins.AA] = R[ins.BBBB]
            elif op in ("move-result", "move-result-object"):
                R[ins.AA] = fr.result
            elif op == "move-result-wide":
                R[ins.AA] = fr.result
                R[ins.AA + 1] = None
            elif op == "add-int":
                R[ins.AA] = i32(R[ins.BB] + R[ins.CC])
            elif op == "add-int/2addr":
                R[ins.A] = i32(R[ins.A] + R[ins.B])
            elif op == "div-int":
                R[ins.AA] = jdiv(R[ins.BB], R[ins.CC])
            elif op == "div-int/2addr":
                R[ins.A] = jdiv(R[ins.A], R[ins.B])
            elif op == "div-int/lit8":
                R[ins.AA] = jdiv(R[ins.BB], i8(ins.CC))
            elif op == "rem-int":
                R[ins.AA] = jrem(R[ins.BB], R[ins.CC])
            elif op == "rem-int/lit8":
                R[ins.AA] = jrem(R[ins.BB], i8(ins.CC))
            elif op == "shr-int/lit8":
                R[ins.AA] = i32(R[ins.BB] >> ins.CC)
            elif op == "shl-int/lit8":
                R[ins.AA] = i32((R[ins.BB] << ins.CC) & 0xFFFFFFFF)
            elif op == "and-int/lit16":
                R[ins.A] = i32(R[ins.B] & ins.CCCC)
            elif op == "or-int/2addr":
                R[ins.A] = i32(R[ins.A] | R[ins.B])
            elif op == "int-to-double":
                R[ins.A] = float(R[ins.B])
                R[ins.A + 1] = None
            elif op == "long-to-int":
                R[ins.A] = i32(int(R[ins.B]) & 0xFFFFFFFF)
            elif op == "add-double":
                R[ins.AA] = as_double(R[ins.BB]) + as_double(R[ins.CC])
                R[ins.AA + 1] = None
            elif op == "sub-double":
                R[ins.AA] = as_double(R[ins.BB]) - as_double(R[ins.CC])
                R[ins.AA + 1] = None
            elif op == "mul-double":
                R[ins.AA] = as_double(R[ins.BB]) * as_double(R[ins.CC])
                R[ins.AA + 1] = None
            elif op == "div-double":
                R[ins.AA] = as_double(R[ins.BB]) / as_double(R[ins.CC])
                R[ins.AA + 1] = None
            elif op in ("cmpg-double", "cmpl-double"):
                a, b = as_double(R[ins.BB]), as_double(R[ins.CC])
                if a != a or b != b:
                    R[ins.AA] = 1 if op == "cmpg-double" else -1
                else:
                    R[ins.AA] = -1 if a < b else (0 if a == b else 1)
            elif op.startswith("if-") or op.startswith("goto"):
                if self.branch(op, ins, R):
                    target = addrs[pc] + 2 * self.offset_of(ins, op)
                    if target not in index:
                        raise RuntimeError("%s target %d not an instruction" % (op, target))
                    nxt = index[target]
            elif op in ("return", "return-object"):
                fr.result = R[ins.AA] if op == "return-object" else i32(R[ins.AA])
                return
            elif op == "return-wide":
                fr.result = R[ins.AA]
                return
            elif op == "return-void":
                fr.result = None
                return
            elif op.startswith("invoke-"):
                regs = self.invoke_regs(ins, R)
                cls, name, desc = self.method_ref(ins.BBBB)
                if op.startswith("invoke-static"):
                    fr.result = self.call(cls, name, desc, regs)
                elif name == "<init>":
                    fr.result = self.call(cls, name, desc, regs[1:], this=regs[0])
                else:
                    fr.result = self.call(cls, name, desc, regs[1:], this=regs[0])
            else:
                raise NotImplementedError("%s at %d in %s" % (op, addrs[pc], m.get_name()))
            if TRACE and m.get_name() in ("sample", "blend"):
                print("   %-22s %-40s %s" % (op, ins.get_output(),
                      [None if x is None else (round(x, 6) if isinstance(x, float) else hex(x) if isinstance(x, int) else x) for x in R]))
            pc = nxt

    def wide_literal(self, ins):
        for attr in ("BBBBBBBBBBBBBBBB", "BBBB", "BBBBBBBB"):
            if hasattr(ins, attr):
                return getattr(ins, attr)
        raise NotImplementedError("const-wide literal")

    @staticmethod
    def offset_of(ins, op):
        kind = type(ins).__name__
        if kind == "Instruction10t":
            return i8(ins.AA)
        if kind == "Instruction20t":
            return i16(ins.AAAA)
        if kind == "Instruction30t":
            return ins.AAAAAAAA
        if kind == "Instruction21t":
            return i16(ins.BBBB)
        return i16(ins.CCCC)

    @staticmethod
    def invoke_regs(ins, R):
        kind = type(ins).__name__
        if kind == "Instruction3rc":
            return [R[ins.CCCC + k] for k in range(ins.AA)]
        if kind == "Instruction35c":
            return [R[r] for r in (ins.C, ins.D, ins.E, ins.F, ins.G)[:ins.A]]
        raise NotImplementedError("invoke format " + kind)

    @staticmethod
    def branch(op, ins, R):
        if op.startswith("goto"):
            return True
        if op in ("if-ge", "if-gt", "if-lt", "if-ne", "if-eq", "if-le"):
            a, b = R[ins.A], R[ins.B]
            return {"if-ge": a >= b, "if-gt": a > b, "if-lt": a < b, "if-ne": a != b,
                    "if-eq": a == b, "if-le": a <= b}[op]
        a = R[ins.AA]
        if op == "if-eqz":
            return a is None or a == 0
        if op == "if-nez":
            return not (a is None or a == 0)
        return {"if-ltz": a < 0, "if-gtz": a > 0, "if-lez": a <= 0, "if-gez": a >= 0}[op]
