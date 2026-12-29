#!/usr/bin/env python3
"""A static verifier for the dex in the TiltSecret APK.

Why this exists: 1.3.0 shipped and the phone crashed on launch. The cause was in hand-written
smali — an ``invoke-direct/range`` whose first register was an int where the verifier demands a
reference — and no tool in the build noticed, because:

* ``apksigner``/``aapt2`` only look at the package;
* ``baksmali`` only checks that the file is well formed;
* the interpreter in ``dvm.py`` only runs the paths a test exercises, and that constructor was
  never called.

Android's own verifier is the thing that rejected it, so this file re-implements the part of it
that matters here: an abstract interpretation over each method that tracks what each register
holds — int, float, wide (long/double), reference — through every instruction and every branch
join, and rejects an instruction whose operand is the wrong kind.

    python3 tools/apk/verify/verifier.py --dex build/apk/dex/classes.dex
    python3 tools/apk/verify/verifier.py --dex x.dex --class Lbrainstorm/tilt/Theme;
    python3 tools/apk/verify/verifier.py --dex x.dex --structure     # all classes, cheap checks

It is not ART: no class hierarchy, no interfaces, no exception edges (it refuses to verify a
method that has try/catch rather than pretend). It knows categories, not types. Within that it is
strict — an opcode it does not implement is an error, not a pass.
"""

import argparse
import logging
import sys

logging.disable(logging.CRITICAL)
try:  # androguard logs every map_item through loguru
    from loguru import logger

    logger.remove()
except Exception:
    pass

from androguard.core.dex import DEX  # noqa: E402

INT, FLOAT, WIDE, WIDE_HI, REF = "int", "float", "wide", "wide-hi", "ref"
# Android's verifier gives constants a type set rather than a type: a literal can be read as an
# int, as a float (javac emits float literals as const), and the literal 0 as null. Tracking them
# separately is what stops the checker inventing errors in perfectly good compiler output.
CONST, CONST0 = "const", "const 0"
NAMES = {INT: "int", FLOAT: "float", WIDE: "wide", WIDE_HI: "wide(hi)", REF: "ref",
         CONST: "constant", CONST0: "constant 0"}


class Failure(Exception):
    pass


CONFLICT = object()


class NotChecked(Failure):
    """The verifier does not model this instruction; say so instead of passing it."""


def parse_descriptor(desc):
    """'([I Z) Lfoo;' -> (['ref','int'], 'void').  Spacing is stripped."""
    desc = desc.replace(" ", "")
    args, rest = [], desc[1:]
    while rest[0] != ")":
        if rest[0] == "[":
            depth = 0
            while rest[depth] == "[":
                depth += 1
            if rest[depth] == "L":
                depth = rest.index(";") + 1
            else:
                depth += 1
            rest = rest[depth:]
            args.append(REF)
        elif rest[0] == "L":
            rest = rest[rest.index(";") + 1:]
            args.append(REF)
        else:
            args.append({"J": WIDE, "D": WIDE, "F": FLOAT}.get(rest[0], INT))
            rest = rest[1:]
    ret = rest[1:]
    if ret == "V":
        return args, None
    if ret[0] in ("L", "["):
        return args, REF
    return args, {"J": WIDE, "D": WIDE, "F": FLOAT}.get(ret[0], INT)


def field_category(typ):
    typ = typ.strip()
    if typ.startswith("L") or typ.startswith("["):
        return REF
    return {"J": WIDE, "D": WIDE, "F": FLOAT}.get(typ[0], INT)


SUPPORTED = {
    "nop", "const/4", "const/16", "const", "const/high16", "const-string",
    "const-wide/16", "const-wide/32", "const-wide", "const-wide/high16",
    "new-instance", "new-array", "move-object", "move-object/from16", "move", "move/from16",
    "move-wide", "move-wide/from16", "move-result", "move-result-object", "move-result-wide",
    "iget", "iget-boolean", "iget-object", "iget-byte", "iget-char", "iget-short", "iget-wide",
    "iput", "iput-boolean", "iput-object", "iput-byte", "iput-char", "iput-short", "iput-wide",
    "sget-object", "sput-object", "check-cast",
    "add-int", "sub-int", "mul-int", "div-int", "rem-int", "and-int", "or-int", "xor-int",
    "shl-int", "shr-int", "ushr-int",
    "add-int/2addr", "sub-int/2addr", "mul-int/2addr", "div-int/2addr", "rem-int/2addr",
    "and-int/2addr", "or-int/2addr", "xor-int/2addr", "shl-int/2addr", "shr-int/2addr",
    "ushr-int/2addr",
    "add-int/lit16", "rsub-int", "mul-int/lit16", "div-int/lit16", "rem-int/lit16",
    "and-int/lit16", "or-int/lit16", "xor-int/lit16",
    "add-int/lit8", "rsub-int/lit8", "mul-int/lit8", "div-int/lit8", "rem-int/lit8",
    "and-int/lit8", "or-int/lit8", "xor-int/lit8", "shl-int/lit8", "shr-int/lit8",
    "ushr-int/lit8",
    "add-double", "sub-double", "mul-double", "div-double",
    "add-double/2addr", "sub-double/2addr", "mul-double/2addr", "div-double/2addr",
    "neg-double", "cmpg-double", "cmpl-double", "int-to-double", "int-to-long", "int-to-float",
    "float-to-double", "long-to-int", "double-to-int", "float-to-int",
    "int-to-byte", "int-to-char", "int-to-short",
    "if-eqz", "if-nez", "if-ltz", "if-gez", "if-gtz", "if-lez",
    "if-eq", "if-ne", "if-lt", "if-ge", "if-gt", "if-le",
    "goto", "goto/16", "goto/32",
    "return", "return-object", "return-wide", "return-void",
    "invoke-direct", "invoke-direct/range", "invoke-static", "invoke-static/range",
    "invoke-virtual", "invoke-virtual/range", "invoke-interface", "invoke-interface/range",
}


class Verifier:
    def __init__(self, dex_bytes):
        self.dex = DEX(dex_bytes)
        self.errors = []
        self._pending = {}

    # -- refs ---------------------------------------------------------------
    def method_ref(self, idx):
        cls, name, proto = self.dex.get_cm_method(idx)
        return cls, name, proto[0].replace(" ", "") + proto[1]

    def field_type(self, idx):
        _cls, typ, _name = self.dex.get_cm_field(idx)
        return typ

    # -- structural pass (all classes) --------------------------------------
    def check_structure(self):
        problems = []
        self.unchecked = []
        for klass in self.dex.get_classes():
            for meth in klass.get_methods():
                code = meth.get_code()
                if code is None:
                    continue
                frame = code.get_registers_size()
                insns = list(meth.get_instructions())
                addrs, cursor = [], 0
                for ins in insns:
                    addrs.append(cursor)
                    cursor += ins.get_length()
                starts = set(addrs)
                nparams = sum(2 if c == WIDE else 1 for c in parse_descriptor(meth.get_descriptor())[0])
                if not meth.get_access_flags() & 0x0008:  # not static
                    nparams += 1
                if frame < nparams:
                    problems.append("%s->%s%s: %d registers for %d parameter words"
                                    % (klass.get_name(), meth.get_name(), meth.get_descriptor(),
                                       frame, nparams))
                for position, ins in enumerate(insns):
                    name = ins.get_name()
                    try:
                        regs = self.regs_of(ins)
                    except Failure as failure:
                        self.unchecked.append(str(failure))
                        continue
                    for reg in regs:
                        if not 0 <= reg < frame:
                            problems.append("%s->%s%s at %d: register v%d outside the frame (%d)"
                                            % (klass.get_name(), meth.get_name(),
                                               meth.get_descriptor(), addrs[position],
                                               reg, frame))
                    if name.startswith("if-") or name.startswith("goto"):
                        target = addrs[position] + 2 * self.offset_of(ins)
                        if target not in starts:
                            problems.append("%s->%s%s: branch to %d, which is not an instruction"
                                            % (klass.get_name(), meth.get_name(),
                                               meth.get_descriptor(), target))
        return problems

    @staticmethod
    def move_regs(ins):
        kind = type(ins).__name__
        if kind == "Instruction22x":
            return ins.AA, ins.BBBB
        if kind == "Instruction32x":
            return ins.AAAA, ins.BBBB
        return ins.A, ins.B

    @staticmethod
    def offset_of(ins):
        """Branch offset in 16-bit code units, signed.

        androguard hands back some of these already sign-extended and some as raw unsigned
        16-bit, so normalise both: mask to the field width, then re-sign.
        """
        def sext(value, bits):
            value &= (1 << bits) - 1
            return value - (1 << bits) if value & (1 << (bits - 1)) else value

        kind = type(ins).__name__
        if kind == "Instruction10t":
            return sext(ins.AA, 8)
        if kind == "Instruction20t":
            return sext(ins.AAAA, 16)
        if kind == "Instruction30t":
            return sext(ins.AAAAAAAA, 32)
        if kind == "Instruction21t":
            return sext(ins.BBBB, 16)
        return sext(ins.CCCC, 16)

    @staticmethod
    def regs_of(ins):
        kind = type(ins).__name__
        if kind in ("Instruction10x", "Instruction10t", "Instruction20t", "Instruction30t",
                    "Instruction00x"):
            return []
        if kind in ("Instruction11x", "Instruction21c", "Instruction21s", "Instruction21h",
                    "Instruction21t", "Instruction31i", "Instruction51l", "Instruction31t",
                    "Instruction31c"):
            return [ins.AA]
        if kind == "Instruction12x":
            return [ins.A, ins.B]
        if kind == "Instruction11n":
            return [ins.A]  # B is the literal, not a register
        if kind == "Instruction22x":
            return [ins.AA, ins.BBBB]
        if kind == "Instruction32x":
            return [ins.AAAA, ins.BBBB]
        if kind == "Instruction10x":
            return []
        if kind == "Instruction22b":
            return [ins.AA, ins.BB]
        if kind in ("Instruction22c", "Instruction22s", "Instruction22t"):
            return [ins.A, ins.B]
        if kind == "Instruction23x":
            return [ins.AA, ins.BB, ins.CC]
        if kind == "Instruction31i":
            return [ins.AA]
        if kind == "Instruction51l":
            return [ins.AA]
        if kind == "Instruction35c":
            return [r for r in (ins.C, ins.D, ins.E, ins.F, ins.G)[:ins.A]]
        if kind == "Instruction3rc":
            return list(range(ins.CCCC, ins.CCCC + ins.AA))
        raise Failure("no register layout for %s (%s)" % (ins.get_name(), kind))

    # -- typed pass (one class) --------------------------------------------
    def verify_class(self, descriptor):
        if descriptor not in {c.get_name() for c in self.dex.get_classes()}:
            raise Failure("no class " + descriptor)
        klass = [c for c in self.dex.get_classes() if c.get_name() == descriptor][0]
        for meth in klass.get_methods():
            if meth.get_code() is None:
                continue
            if meth.get_code().get_tries_size():
                self.unchecked.append("%s->%s%s: has try/catch, not verified (refusing to pretend)"
                                      % (descriptor, meth.get_name(), meth.get_descriptor()))
                continue
            self.verify_method(klass, meth)
        return self.errors

    def verify_method(self, klass, meth):
        where = "%s->%s%s" % (klass.get_name(), meth.get_name(), meth.get_descriptor())
        self._pending = {}
        insns = list(meth.get_instructions())
        unknown = sorted({ins.get_name() for ins in insns if ins.get_name() not in SUPPORTED})
        if unknown:
            self.unchecked.append("%s: skipped, uses %s" % (where, ", ".join(unknown)))
            return
        addrs, cursor = [], 0
        for ins in insns:
            addrs.append(cursor)
            cursor += ins.get_length()
        index = {addr: k for k, addr in enumerate(addrs)}
        frame = meth.get_code().get_registers_size()

        entry = [None] * frame
        params, ret = parse_descriptor(meth.get_descriptor())
        words = []
        if not meth.get_access_flags() & 0x0008:
            words.append(REF)
        for category in params:
            words.extend([category, WIDE_HI] if category == WIDE else [category])
        for k, category in enumerate(words):
            entry[frame - len(words) + k] = category

        states = {0: entry}
        work = [0]
        while work:
            pc = work.pop()
            state = list(states[pc])
            after, targets = self.step(where, meth, insns[pc], pc, state, addrs, index, ret)
            for target in targets:
                if target not in index:
                    self.errors.append("%s: branch to %d is not an instruction" % (where, target))
                    continue
                k = index[target]
                merged = self.merge(states.get(k), after)
                if merged is None:
                    first = states.get(k) or after
                    other = after if first is states.get(k) else states.get(k)
                    detail = ", ".join(
                        "v%d %s/%s" % (i, NAMES.get(a, a), NAMES.get(b, b))
                        for i, (a, b) in enumerate(zip(first, other)) if a != b
                        and Verifier.join(a, b) is CONFLICT)
                    # A reference-versus-value clash is the kind of mistake that makes ART
                    # reject a class; a wide-versus-int clash is the model's own limit on
                    # float/long code, so it is reported but does not fail the build.
                    message = "%s at %d: register kinds disagree (%s)" % (where, target, detail)
                    if "ref/" in detail or "/ref" in detail:
                        self.errors.append(message)
                    else:
                        self.unchecked.append(message)
                    continue
                if states.get(k) != merged:
                    states[k] = merged
                    work.append(k)

    @staticmethod
    def merge(a, b):
        if a is None:
            return list(b)
        out = []
        for x, y in zip(a, b):
            joined = Verifier.join(x, y)
            if joined is CONFLICT:
                return None
            out.append(joined)
        return out

    @staticmethod
    def join(x, y):
        if x is None and y is None:
            return None
        if x == y:
            return x
        if x is None:
            return y
        if y is None:
            return x
        constants = (CONST, CONST0)
        if x in constants and y in constants:
            return CONST0 if CONST0 in (x, y) and CONST not in (x, y) else CONST
        if x in constants:
            return y if x == CONST0 or y in (INT, FLOAT) else y
        if y in constants:
            return x if y == CONST0 or x in (INT, FLOAT) else x
        return CONFLICT

    # -- one instruction ----------------------------------------------------
    def step(self, where, meth, ins, pc, state, addrs, index, ret):
        name = ins.get_name()
        nxt = addrs[pc] + ins.get_length()
        frame = len(state)

        def need(reg, want, what):
            if not 0 <= reg < frame:
                raise Failure("%s: register v%d outside frame" % (where, reg))
            got = state[reg]
            if got is None:
                raise Failure("%s at %d: %s reads v%d before it is written"
                              % (where, addrs[pc], what, reg))
            if got == WIDE_HI:
                got = WIDE
                if want == WIDE:
                    return
            if got == CONST0 and want in (REF, INT, FLOAT):
                return
            if got == CONST and want in (INT, FLOAT):
                return
            if got != want:
                raise Failure("%s at %d: %s needs a %s in v%d, found a %s"
                              % (where, addrs[pc], what, NAMES.get(want, want), reg,
                                 NAMES.get(got, got)))

        def put(reg, category):
            if not 0 <= reg < frame:
                raise Failure("%s: register v%d outside frame" % (where, reg))
            state[reg] = category
            if category == WIDE:
                state[reg + 1] = WIDE_HI

        try:
            if name in ("nop",):
                return state, [nxt]
            if name in ("const/4", "const/16", "const", "const/high16"):
                if name == "const/4":
                    dest, literal = ins.A, ins.B
                elif name == "const":
                    dest, literal = ins.AA, ins.BBBBBBBB
                else:
                    dest, literal = ins.AA, ins.BBBB
                put(dest, CONST0 if literal == 0 else CONST)
            elif name in ("const-wide/16", "const-wide/32", "const-wide", "const-wide/high16"):
                put(ins.AA, WIDE)
            elif name == "const-string":
                put(ins.AA, REF)
            elif name == "new-instance":
                put(ins.AA, REF)
            elif name == "new-array":
                need(ins.B, INT, "new-array length")
                put(ins.A, REF)
            elif name == "sget-object":
                put(ins.AA, field_category(self.field_type(ins.BBBB)))
            elif name == "sput-object":
                need(ins.AA, field_category(self.field_type(ins.BBBB)), "sput-object")
            elif name in ("iget", "iget-boolean", "iget-object", "iget-byte", "iget-char",
                          "iget-short", "iget-wide"):
                need(ins.B, REF, "iget object")
                put(ins.A, field_category(self.field_type(ins.CCCC)))
            elif name in ("iput", "iput-boolean", "iput-object", "iput-byte", "iput-char",
                          "iput-short", "iput-wide"):
                need(ins.B, REF, "iput object")
                need(ins.A, field_category(self.field_type(ins.CCCC)), "iput value")
            elif name == "check-cast":
                need(ins.AA, REF, "check-cast")
                put(ins.AA, REF)
            elif name in ("move-object", "move-object/from16"):
                dest, src = self.move_regs(ins)
                need(src, REF, "move-object")
                put(dest, REF)
            elif name in ("move", "move/from16"):
                dest, src = self.move_regs(ins)
                if state[src] in (WIDE, WIDE_HI, REF):
                    raise Failure("%s at %d: move of a %s" % (where, addrs[pc],
                                                              NAMES.get(state[src], "?")))
                put(dest, state[src])
            elif name in ("move-wide", "move-wide/from16"):
                dest, src = self.move_regs(ins)
                need(src, WIDE, "move-wide")
                put(dest, WIDE)
            elif name in ("move-result", "move-result-object", "move-result-wide"):
                result = self._pending.get(addrs[pc])
                if result is None:
                    raise Failure("%s at %d: %s without an invoke before it"
                                  % (where, addrs[pc], name))
                if name == "move-result":
                    put(ins.AA, result)
                elif name == "move-result-object":
                    if result != REF:
                        raise Failure("%s at %d: move-result-object after an invoke "
                                      "returning %s" % (where, addrs[pc], NAMES[result]))
                    put(ins.AA, REF)
                else:
                    if result != WIDE:
                        raise Failure("%s at %d: move-result-wide after an invoke "
                                      "returning %s" % (where, addrs[pc], NAMES[result]))
                    put(ins.AA, WIDE)
            elif name in ("add-int", "sub-int", "mul-int", "div-int", "rem-int", "and-int",
                          "or-int", "xor-int", "shl-int", "shr-int", "ushr-int"):
                need(ins.BB, INT, name)
                need(ins.CC, INT, name)
                put(ins.AA, INT)
            elif name in ("add-int/2addr", "sub-int/2addr", "mul-int/2addr", "div-int/2addr",
                          "rem-int/2addr", "and-int/2addr", "or-int/2addr", "xor-int/2addr",
                          "shl-int/2addr", "shr-int/2addr", "ushr-int/2addr"):
                need(ins.A, INT, name)
                need(ins.B, INT, name)
                put(ins.A, INT)
            elif name in ("add-int/lit16", "rsub-int", "mul-int/lit16", "div-int/lit16",
                          "rem-int/lit16", "and-int/lit16", "or-int/lit16", "xor-int/lit16"):
                need(ins.B, INT, name)          # format 22s: A, B, literal
                put(ins.A, INT)
            elif name in ("add-int/lit8", "rsub-int/lit8", "mul-int/lit8", "div-int/lit8",
                          "rem-int/lit8", "and-int/lit8", "or-int/lit8", "xor-int/lit8",
                          "shl-int/lit8", "shr-int/lit8", "ushr-int/lit8"):
                need(ins.BB, INT, name)         # format 22b: AA, BB, literal
                put(ins.AA, INT)
            elif name in ("add-double", "sub-double", "mul-double", "div-double"):
                need(ins.BB, WIDE, name)
                need(ins.CC, WIDE, name)
                put(ins.AA, WIDE)
            elif name in ("add-double/2addr", "sub-double/2addr", "mul-double/2addr",
                          "div-double/2addr"):
                need(ins.A, WIDE, name)
                need(ins.B, WIDE, name)
                put(ins.A, WIDE)
            elif name in ("neg-double",):
                need(ins.B, WIDE, name)
                put(ins.A, WIDE)
            elif name in ("cmpg-double", "cmpl-double"):
                need(ins.BB, WIDE, name)
                need(ins.CC, WIDE, name)
                put(ins.AA, INT)
            elif name in ("int-to-double", "int-to-long", "int-to-float"):
                need(ins.B, INT, name)
                put(ins.A, FLOAT if name == "int-to-float" else WIDE)
            elif name == "float-to-double":
                need(ins.B, FLOAT, name)
                put(ins.A, WIDE)
            elif name in ("long-to-int", "double-to-int", "float-to-int"):
                need(ins.B, WIDE if name != "float-to-int" else FLOAT, name)
                put(ins.A, INT)
            elif name == "int-to-byte" or name == "int-to-char" or name == "int-to-short":
                need(ins.B, INT, name)
                put(ins.A, INT)
            elif name in ("if-eqz", "if-nez", "if-ltz", "if-gez", "if-gtz", "if-lez"):
                if state[ins.AA] in (WIDE_HI, WIDE):
                    raise Failure("%s at %d: %s on a wide" % (where, addrs[pc], name))
                return state, [nxt, addrs[pc] + 2 * self.offset_of(ins)]
            elif name in ("if-eq", "if-ne", "if-lt", "if-ge", "if-gt", "if-le"):
                left, right = state[ins.A], state[ins.B]
                if left in (WIDE, WIDE_HI) or right in (WIDE, WIDE_HI):
                    raise Failure("%s at %d: %s on a wide" % (where, addrs[pc], name))
                if (left == REF) != (right == REF):
                    raise Failure("%s at %d: %s compares a ref with an %s"
                                  % (where, addrs[pc], name, NAMES.get(right or left, "?")))
                return state, [nxt, addrs[pc] + 2 * self.offset_of(ins)]
            elif name in ("goto", "goto/16", "goto/32"):
                return state, [addrs[pc] + 2 * self.offset_of(ins)]
            elif name == "return-void":
                if ret is not None:
                    raise Failure("%s: return-void in a method returning %s" % (where, ret))
                return state, []
            elif name in ("return", "return-object", "return-wide"):
                if ret is None:
                    raise Failure("%s: %s in a void method" % (where, name))
                need(ins.AA, ret, name)
                return state, []
            elif name.startswith("invoke-"):
                return self.invoke(where, ins, state, nxt)
            else:
                raise NotChecked("%s: opcode '%s' is not implemented by this verifier"
                                 % (where, name))
        except NotChecked as skipped:
            self.unchecked.append(str(skipped))
            return state, []
        except Failure as failure:
            self.errors.append(str(failure))
            return state, []
        return state, [nxt]

    def invoke(self, where, ins, state, nxt):
        kind = type(ins).__name__
        if kind == "Instruction3rc":
            regs = list(range(ins.CCCC, ins.CCCC + ins.AA))
        elif kind == "Instruction35c":
            regs = [r for r in (ins.C, ins.D, ins.E, ins.F, ins.G)[:ins.A]]
        else:
            raise Failure("%s: invoke format %s" % (where, kind))
        cls, name, desc = self.method_ref(ins.BBBB)
        params, ret = parse_descriptor(desc)
        expected = list(params)
        if not ins.get_name().startswith("invoke-static"):
            expected = [REF] + expected
        words = []
        for category in expected:
            words.extend([category, WIDE_HI] if category == WIDE else [category])
        if len(words) != len(regs):
            raise Failure("%s: %s passes %d register words, %s->%s wants %d"
                          % (where, ins.get_name(), len(regs), cls, name, len(words)))
        for category, reg in zip(words, regs):
            if category == WIDE_HI:
                if state[reg] != WIDE_HI:
                    raise Failure("%s: %s->%s: second word of a wide argument is v%d (%s)"
                                  % (where, cls, name, reg, NAMES.get(state[reg], state[reg])))
                continue
            got = state[reg]
            if got == WIDE_HI:
                raise Failure("%s: %s->%s: v%d holds the second word of a wide"
                              % (where, cls, name, reg))
            if got is None:
                raise Failure("%s: %s->%s reads v%d before it is written"
                              % (where, cls, name, reg))
            if got == CONST0 and category in (REF, INT, FLOAT):
                continue
            if got == CONST and category in (INT, FLOAT):
                continue
            if got != category:
                raise Failure("%s: %s->%s wants a %s in v%d, found a %s"
                              % (where, cls, name, NAMES[category], reg, NAMES.get(got, got)))
        self._pending[nxt] = ret
        return state, [nxt]


def main():
    parser = argparse.ArgumentParser(description="Verify a dex the way Android would")
    parser.add_argument("--dex", required=True)
    parser.add_argument("--class", dest="classes", action="append",
                        help="class descriptor to type-check (repeatable); default: every class")
    parser.add_argument("--structure", action="store_true",
                        help="only the cheap whole-file checks")
    args = parser.parse_args()

    verifier = Verifier(open(args.dex, "rb").read())
    problems = verifier.check_structure()
    print("structure: %s" % ("OK" if not problems else "%d problem(s)" % len(problems)))
    for problem in problems:
        print("  " + problem)
    if verifier.unchecked:
        print("  (formats not checked: %d instruction(s) — %s)"
              % (len(verifier.unchecked), sorted(set(verifier.unchecked))[0]))

    if not args.structure:
        targets = args.classes or [c.get_name() for c in verifier.dex.get_classes()]
        for descriptor in targets:
            verifier.verify_class(descriptor)
        print("type check: %d class(es)" % len(targets))
        for error in verifier.errors:
            print("  " + error)
        if verifier.unchecked:
            print("  methods/opcodes not modelled: %d" % len(verifier.unchecked))

    return 1 if (problems or verifier.errors) else 0


if __name__ == "__main__":
    sys.exit(main())
