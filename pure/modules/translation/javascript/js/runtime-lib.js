// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

const Big = function() {
  "use strict";
  var Big2, DP = 20, RM = 1, MAX_DP = 1e6, MAX_POWER = 1e6, NE = -7, PE = 21, STRICT = false, NAME = "[big.js] ", INVALID = NAME + "Invalid ", INVALID_DP = INVALID + "decimal places", INVALID_RM = INVALID + "rounding mode", DIV_BY_ZERO = NAME + "Division by zero", P = {}, UNDEFINED = void 0, NUMERIC = /^-?(\d+(\.\d*)?|\.\d+)(e[+-]?\d+)?$/i;
  function _Big_() {
    function Big3(n) {
      var x = this;
      if (!(x instanceof Big3)) return n === UNDEFINED ? _Big_() : new Big3(n);
      if (n instanceof Big3) {
        x.s = n.s;
        x.e = n.e;
        x.c = n.c.slice();
      } else {
        if (typeof n !== "string") {
          if (Big3.strict === true && typeof n !== "bigint") {
            throw TypeError(INVALID + "value");
          }
          n = n === 0 && 1 / n < 0 ? "-0" : String(n);
        }
        parse(x, n);
      }
      x.constructor = Big3;
    }
    Big3.prototype = P;
    Big3.DP = DP;
    Big3.RM = RM;
    Big3.NE = NE;
    Big3.PE = PE;
    Big3.strict = STRICT;
    Big3.roundDown = 0;
    Big3.roundHalfUp = 1;
    Big3.roundHalfEven = 2;
    Big3.roundUp = 3;
    return Big3;
  }
  function parse(x, n) {
    var e, i, nl;
    if (!NUMERIC.test(n)) {
      throw Error(INVALID + "number");
    }
    x.s = n.charAt(0) == "-" ? (n = n.slice(1), -1) : 1;
    if ((e = n.indexOf(".")) > -1) n = n.replace(".", "");
    if ((i = n.search(/e/i)) > 0) {
      if (e < 0) e = i;
      e += +n.slice(i + 1);
      n = n.substring(0, i);
    } else if (e < 0) {
      e = n.length;
    }
    nl = n.length;
    for (i = 0; i < nl && n.charAt(i) == "0"; ) ++i;
    if (i == nl) {
      x.c = [x.e = 0];
    } else {
      for (; nl > 0 && n.charAt(--nl) == "0"; ) ;
      x.e = e - i - 1;
      x.c = [];
      for (e = 0; i <= nl; ) x.c[e++] = +n.charAt(i++);
    }
    return x;
  }
  function round(x, sd, rm, more) {
    var xc = x.c;
    if (rm === UNDEFINED) rm = x.constructor.RM;
    if (rm !== 0 && rm !== 1 && rm !== 2 && rm !== 3) {
      throw Error(INVALID_RM);
    }
    if (sd < 1) {
      more = rm === 3 && (more || !!xc[0]) || sd === 0 && (rm === 1 && xc[0] >= 5 || rm === 2 && (xc[0] > 5 || xc[0] === 5 && (more || xc[1] !== UNDEFINED)));
      xc.length = 1;
      if (more) {
        x.e = x.e - sd + 1;
        xc[0] = 1;
      } else {
        xc[0] = x.e = 0;
      }
    } else if (sd < xc.length) {
      more = rm === 1 && xc[sd] >= 5 || rm === 2 && (xc[sd] > 5 || xc[sd] === 5 && (more || xc[sd + 1] !== UNDEFINED || xc[sd - 1] & 1)) || rm === 3 && (more || !!xc[0]);
      xc.length = sd;
      if (more) {
        for (; ++xc[--sd] > 9; ) {
          xc[sd] = 0;
          if (sd === 0) {
            ++x.e;
            xc.unshift(1);
            break;
          }
        }
      }
      for (sd = xc.length; !xc[--sd]; ) xc.pop();
    }
    return x;
  }
  function stringify(x, doExponential, isNonzero) {
    var e = x.e, s = x.c.join(""), n = s.length;
    if (doExponential) {
      s = s.charAt(0) + (n > 1 ? "." + s.slice(1) : "") + (e < 0 ? "e" : "e+") + e;
    } else if (e < 0) {
      for (; ++e; ) s = "0" + s;
      s = "0." + s;
    } else if (e > 0) {
      if (++e > n) {
        for (e -= n; e--; ) s += "0";
      } else if (e < n) {
        s = s.slice(0, e) + "." + s.slice(e);
      }
    } else if (n > 1) {
      s = s.charAt(0) + "." + s.slice(1);
    }
    return x.s < 0 && isNonzero ? "-" + s : s;
  }
  P.abs = function() {
    var x = new this.constructor(this);
    x.s = 1;
    return x;
  };
  P.cmp = function(y) {
    var isneg, x = this, xc = x.c, yc = (y = new x.constructor(y)).c, i = x.s, j = y.s, k = x.e, l = y.e;
    if (!xc[0] || !yc[0]) return !xc[0] ? !yc[0] ? 0 : -j : i;
    if (i != j) return i;
    isneg = i < 0;
    if (k != l) return k > l ^ isneg ? 1 : -1;
    j = (k = xc.length) < (l = yc.length) ? k : l;
    for (i = -1; ++i < j; ) {
      if (xc[i] != yc[i]) return xc[i] > yc[i] ^ isneg ? 1 : -1;
    }
    return k == l ? 0 : k > l ^ isneg ? 1 : -1;
  };
  P.div = function(y) {
    var x = this, Big3 = x.constructor, a = x.c, b = (y = new Big3(y)).c, k = x.s == y.s ? 1 : -1, dp = Big3.DP;
    if (dp !== ~~dp || dp < 0 || dp > MAX_DP) {
      throw Error(INVALID_DP);
    }
    if (!b[0]) {
      throw Error(DIV_BY_ZERO);
    }
    if (!a[0]) {
      y.s = k;
      y.c = [y.e = 0];
      return y;
    }
    var bl, bt, n, cmp, ri, bz = b.slice(), ai = bl = b.length, al = a.length, r = a.slice(0, bl), rl = r.length, q = y, qc = q.c = [], qi = 0, p = dp + (q.e = x.e - y.e) + 1;
    q.s = k;
    k = p < 0 ? 0 : p;
    bz.unshift(0);
    for (; rl++ < bl; ) r.push(0);
    do {
      for (n = 0; n < 10; n++) {
        if (bl != (rl = r.length)) {
          cmp = bl > rl ? 1 : -1;
        } else {
          for (ri = -1, cmp = 0; ++ri < bl; ) {
            if (b[ri] != r[ri]) {
              cmp = b[ri] > r[ri] ? 1 : -1;
              break;
            }
          }
        }
        if (cmp < 0) {
          for (bt = rl == bl ? b : bz; rl; ) {
            if (r[--rl] < bt[rl]) {
              ri = rl;
              for (; ri && !r[--ri]; ) r[ri] = 9;
              --r[ri];
              r[rl] += 10;
            }
            r[rl] -= bt[rl];
          }
          for (; !r[0]; ) r.shift();
        } else {
          break;
        }
      }
      qc[qi++] = cmp ? n : ++n;
      if (r[0] && cmp) r[rl] = a[ai] || 0;
      else r = [a[ai]];
    } while ((ai++ < al || r[0] !== UNDEFINED) && k--);
    if (!qc[0] && qi != 1) {
      qc.shift();
      q.e--;
      p--;
    }
    if (qi > p) round(q, p, Big3.RM, r[0] !== UNDEFINED);
    return q;
  };
  P.eq = function(y) {
    return this.cmp(y) === 0;
  };
  P.gt = function(y) {
    return this.cmp(y) > 0;
  };
  P.gte = function(y) {
    return this.cmp(y) > -1;
  };
  P.lt = function(y) {
    return this.cmp(y) < 0;
  };
  P.lte = function(y) {
    return this.cmp(y) < 1;
  };
  P.minus = P.sub = function(y) {
    var i, j, t, xlty, x = this, Big3 = x.constructor, a = x.s, b = (y = new Big3(y)).s;
    if (a != b) {
      y.s = -b;
      return x.plus(y);
    }
    var xc = x.c.slice(), xe = x.e, yc = y.c, ye = y.e;
    if (!xc[0] || !yc[0]) {
      if (yc[0]) {
        y.s = -b;
      } else if (xc[0]) {
        y = new Big3(x);
      } else {
        y.s = 1;
      }
      return y;
    }
    if (a = xe - ye) {
      if (xlty = a < 0) {
        a = -a;
        t = xc;
      } else {
        ye = xe;
        t = yc;
      }
      t.reverse();
      for (b = a; b--; ) t.push(0);
      t.reverse();
    } else {
      j = ((xlty = xc.length < yc.length) ? xc : yc).length;
      for (a = b = 0; b < j; b++) {
        if (xc[b] != yc[b]) {
          xlty = xc[b] < yc[b];
          break;
        }
      }
    }
    if (xlty) {
      t = xc;
      xc = yc;
      yc = t;
      y.s = -y.s;
    }
    if ((b = (j = yc.length) - (i = xc.length)) > 0) for (; b--; ) xc[i++] = 0;
    for (b = i; j > a; ) {
      if (xc[--j] < yc[j]) {
        for (i = j; i && !xc[--i]; ) xc[i] = 9;
        --xc[i];
        xc[j] += 10;
      }
      xc[j] -= yc[j];
    }
    for (; xc[--b] === 0; ) xc.pop();
    for (; xc[0] === 0; ) {
      xc.shift();
      --ye;
    }
    if (!xc[0]) {
      y.s = 1;
      xc = [ye = 0];
    }
    y.c = xc;
    y.e = ye;
    return y;
  };
  P.mod = function(y) {
    var ygtx, x = this, Big3 = x.constructor, a = x.s, b = (y = new Big3(y)).s;
    if (!y.c[0]) {
      throw Error(DIV_BY_ZERO);
    }
    x.s = y.s = 1;
    ygtx = y.cmp(x) == 1;
    x.s = a;
    y.s = b;
    if (ygtx) return new Big3(x);
    a = Big3.DP;
    b = Big3.RM;
    Big3.DP = Big3.RM = 0;
    x = x.div(y);
    Big3.DP = a;
    Big3.RM = b;
    return this.minus(x.times(y));
  };
  P.neg = function() {
    var x = new this.constructor(this);
    x.s = -x.s;
    return x;
  };
  P.plus = P.add = function(y) {
    var e, k, t, x = this, Big3 = x.constructor;
    y = new Big3(y);
    if (x.s != y.s) {
      y.s = -y.s;
      return x.minus(y);
    }
    var xe = x.e, xc = x.c, ye = y.e, yc = y.c;
    if (!xc[0] || !yc[0]) {
      if (!yc[0]) {
        if (xc[0]) {
          y = new Big3(x);
        } else {
          y.s = x.s;
        }
      }
      return y;
    }
    xc = xc.slice();
    if (e = xe - ye) {
      if (e > 0) {
        ye = xe;
        t = yc;
      } else {
        e = -e;
        t = xc;
      }
      t.reverse();
      for (; e--; ) t.push(0);
      t.reverse();
    }
    if (xc.length - yc.length < 0) {
      t = yc;
      yc = xc;
      xc = t;
    }
    e = yc.length;
    for (k = 0; e; xc[e] %= 10) k = (xc[--e] = xc[e] + yc[e] + k) / 10 | 0;
    if (k) {
      xc.unshift(k);
      ++ye;
    }
    for (e = xc.length; xc[--e] === 0; ) xc.pop();
    y.c = xc;
    y.e = ye;
    return y;
  };
  P.pow = function(n) {
    var x = this, one = new x.constructor("1"), y = one, isneg = n < 0;
    if (n !== ~~n || n < -MAX_POWER || n > MAX_POWER) {
      throw Error(INVALID + "exponent");
    }
    if (isneg) n = -n;
    for (; ; ) {
      if (n & 1) y = y.times(x);
      n >>= 1;
      if (!n) break;
      x = x.times(x);
    }
    return isneg ? one.div(y) : y;
  };
  P.prec = function(sd, rm) {
    if (sd !== ~~sd || sd < 1 || sd > MAX_DP) {
      throw Error(INVALID + "precision");
    }
    return round(new this.constructor(this), sd, rm);
  };
  P.round = function(dp, rm) {
    if (dp === UNDEFINED) dp = 0;
    else if (dp !== ~~dp || dp < -MAX_DP || dp > MAX_DP) {
      throw Error(INVALID_DP);
    }
    return round(new this.constructor(this), dp + this.e + 1, rm);
  };
  P.sqrt = function() {
    var r, c, t, x = this, Big3 = x.constructor, s = x.s, e = x.e, half = new Big3("0.5");
    if (!x.c[0]) return new Big3(x);
    if (s < 0) {
      throw Error(NAME + "No square root");
    }
    s = Math.sqrt(+stringify(x, true, true));
    if (s === 0 || s === 1 / 0) {
      c = x.c.join("");
      if (!(c.length + e & 1)) c += "0";
      s = Math.sqrt(c);
      e = ((e + 1) / 2 | 0) - (e < 0 || e & 1);
      r = new Big3((s == 1 / 0 ? "5e" : (s = s.toExponential()).slice(0, s.indexOf("e") + 1)) + e);
    } else {
      r = new Big3(s + "");
    }
    e = r.e + (Big3.DP += 4);
    do {
      t = r;
      r = half.times(t.plus(x.div(t)));
    } while (t.c.slice(0, e).join("") !== r.c.slice(0, e).join(""));
    return round(r, (Big3.DP -= 4) + r.e + 1, Big3.RM);
  };
  P.times = P.mul = function(y) {
    var c, x = this, Big3 = x.constructor, xc = x.c, yc = (y = new Big3(y)).c, a = xc.length, b = yc.length, i = x.e, j = y.e;
    y.s = x.s == y.s ? 1 : -1;
    if (!xc[0] || !yc[0]) {
      y.c = [y.e = 0];
      return y;
    }
    y.e = i + j;
    if (a < b) {
      c = xc;
      xc = yc;
      yc = c;
      j = a;
      a = b;
      b = j;
    }
    for (c = new Array(j = a + b); j--; ) c[j] = 0;
    for (i = b; i--; ) {
      b = 0;
      for (j = a + i; j > i; ) {
        b = c[j] + yc[i] * xc[j - i - 1] + b;
        c[j--] = b % 10;
        b = b / 10 | 0;
      }
      c[j] = b;
    }
    if (b) ++y.e;
    else c.shift();
    for (i = c.length; !c[--i]; ) c.pop();
    y.c = c;
    return y;
  };
  P.toExponential = function(dp, rm) {
    var x = this, n = x.c[0];
    if (dp !== UNDEFINED) {
      if (dp !== ~~dp || dp < 0 || dp > MAX_DP) {
        throw Error(INVALID_DP);
      }
      x = round(new x.constructor(x), ++dp, rm);
      for (; x.c.length < dp; ) x.c.push(0);
    }
    return stringify(x, true, !!n);
  };
  P.toFixed = function(dp, rm) {
    var x = this, n = x.c[0];
    if (dp !== UNDEFINED) {
      if (dp !== ~~dp || dp < 0 || dp > MAX_DP) {
        throw Error(INVALID_DP);
      }
      x = round(new x.constructor(x), dp + x.e + 1, rm);
      for (dp = dp + x.e + 1; x.c.length < dp; ) x.c.push(0);
    }
    return stringify(x, false, !!n);
  };
  P.toJSON = P.toString = function() {
    var x = this, Big3 = x.constructor;
    return stringify(x, x.e <= Big3.NE || x.e >= Big3.PE, !!x.c[0]);
  };
  P.toNumber = function() {
    var n = +stringify(this, true, true);
    if (this.constructor.strict === true && !this.eq(n.toString())) {
      throw Error(NAME + "Imprecise conversion");
    }
    return n;
  };
  P.toPrecision = function(sd, rm) {
    var x = this, Big3 = x.constructor, n = x.c[0];
    if (sd !== UNDEFINED) {
      if (sd !== ~~sd || sd < 1 || sd > MAX_DP) {
        throw Error(INVALID + "precision");
      }
      x = round(new Big3(x), sd, rm);
      for (; x.c.length < sd; ) x.c.push(0);
    }
    return stringify(x, sd <= x.e || x.e <= Big3.NE || x.e >= Big3.PE, !!n);
  };
  P.valueOf = function() {
    var x = this, Big3 = x.constructor;
    if (Big3.strict === true) {
      throw Error(NAME + "valueOf disallowed");
    }
    return stringify(x, x.e <= Big3.NE || x.e >= Big3.PE, true);
  };
  Big2 = _Big_();
  Big2["default"] = Big2.Big = Big2;
  return Big2;
}();
Big.prototype.__isDec = true;
Big.DP = 40;
Big.RM = 2;
function __isDec(x) {
  return x instanceof Big;
}
// A Decimal has a scale, the count of its digits after the point: `3.10d` has two, and prints them. A Big keeps
// its digits with no trailing zero, so the scale sits beside it (`sc`), set where a Decimal is made: read from a
// text (the digits written), or computed (the rule of the operation). A Big with none has the scale of its digits.
function __digitsScale(b) {
  return Math.max(0, b.c.length - b.e - 1);
}
function __scaleOf(b) {
  return b.sc !== void 0 ? b.sc : __digitsScale(b);
}
// `b` is a Big just made, which nothing else holds: no Decimal a program can see is changed.
function __scaled(b, scale) {
  b.sc = Math.max(scale, __digitsScale(b));
  return b;
}
const __bigToString = Big.prototype.toString;
Big.prototype.toJSON = Big.prototype.toString = function() {
  return this.sc !== void 0 && this.sc > __digitsScale(this) ? this.toFixed(this.sc) : __bigToString.call(this);
};
function __dec(x) {
  if (x instanceof Big) return x;
  if (typeof x === "bigint") return new Big(x.toString());
  if (typeof x === "string") return __parseDec(x);
  return new Big(x);
}
const __DECIMAL = /^[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?$/;
// The failure of every native that reads a value from a text it cannot read: the one of parseInteger.
function __unreadable(text) {
  return new Error('For input string: "' + text + '"');
}
function __parseDec(x) {
  const text = String(x).trim().replace(/[dD]$/, "").replace(/^\+/, "");
  if (!__DECIMAL.test(text)) throw __unreadable(String(x).trim());
  const fraction = /^[^eE]*\.(\d*)$/.exec(text);
  return __scaled(new Big(text), fraction ? fraction[1].length : 0);
}
// The scale of a sum or a difference is the larger of its operands; of a product, their sum.
function __decPlus(a, b) {
  const A = __dec(a), B = __dec(b);
  return __scaled(A.plus(B), Math.max(__scaleOf(A), __scaleOf(B)));
}
function __decMinus(a, b) {
  const A = __dec(a), B = __dec(b);
  return __scaled(A.minus(B), Math.max(__scaleOf(A), __scaleOf(B)));
}
function __decTimes(a, b) {
  const A = __dec(a), B = __dec(b);
  return __scaled(A.times(B), __scaleOf(A) + __scaleOf(B));
}
function __assert(c, m) {
  if (!c) {
    // The message is LAZY by design — `assert($cond, | 'expensive ' + $detail)` builds it only on
    // failure — so a function here has to be CALLED. `String(fn)` stringifies a function to its
    // SOURCE, which turned every lazy assert message into a dump of the generated lambda and hid
    // what actually failed (the pdb golden runner reported `() => __add(__add(__toString(__size(
    // findings)), ' difference(s) from the Java golden, first: '), __at(findings, 0n))` instead of
    // the difference). A Pure message is always a String, never a function value, so this is safe.
    throw new Error(String(typeof m === "function" ? m() : m));
  }
  return true;
}
// assertEquals / assertSize — the VALUE IS A PARAMETER here, so each argument
// expression is evaluated exactly once and the failure message is built only on
// failure. The coders used to place the translated `actual` AST into the output
// twice (once for the comparison, once interpolated into an eagerly-built
// message), which silently RE-RAN it. Harmless for `1 + 2`; for a PCT adapter
// lambda it meant a second canonicalize + translate + compile + eval on every
// PASSING assertion — 2x the work, and 2x the sources the gallery displayed.
// An object read from a pdb holds what was asked of it so far, and reads the rest when it is asked (the platform's
// marshal.js, Unread). What works on an object as a whole — its keys, its own properties — asks for all of it first.
const __UNREAD = Symbol.for("pure.unread");
function __whole(v) {
  const unread = v[__UNREAD];
  if (unread !== void 0) unread.all();
  return v;
}
// Whether `v` holds a value of its own for `name`, read by now when it was not.
function __holds(v, name) {
  if (Object.hasOwn(v, name)) return true;
  return v[__UNREAD] !== void 0 && v[name] !== void 0 && Object.hasOwn(v, name);
}
function __unwrapAtomicValue(v) {
  while (v !== null && typeof v === "object" && !Array.isArray(v) && __holds(v, "value")) {
    const cgt = v.classifierGenericType;
    const singleton = cgt && cgt.__purePath;
    const t = cgt && cgt.type;
    const isAtomic = typeof singleton === "string"
      ? singleton.endsWith("GenericType_platform_pure_metamodel_valuespecification_AtomicValue")
      : (t && t.__purePath) === "platform::pure::metamodel::valuespecification::AtomicValue";
    if (!isAtomic || v.value === undefined || v.value === null) break;
    v = v.value;
  }
  return v;
}
// ---------------------------------------------------------------------------
// Pure stack traces. The serializer leaves position markers in generated code
// (serialization.pure): `/*@L:C*/` before a call site, `/*@fn sid:L:C name*/`
// before a function, `/*@lambda sid:L:C*/` before a lambda's arrow. When an
// error reaches Pure (assertError, tryEval) its V8 call sites are mapped back
// through them: a frame whose enclosing function literal is immediately
// preceded by a function or lambda marker is a Pure frame, located at the
// nearest call marker before the frame's position. Every other frame
// (runtime-lib, host code, coder IIFEs) is skipped. The format matches
// Truffle's PureStackFormatter: `<name> (<sourceId>:<line>c<column>)`.
// Needs V8 call sites and a host that returns a frame's source text
// (__hostSourceText); elsewhere the trace is empty.
// ---------------------------------------------------------------------------
if (typeof Error.captureStackTrace === "function" && !globalThis.__pureCallSitesInstalled) {
  globalThis.__pureCallSitesInstalled = true;
  const previous = Error.prepareStackTrace;
  Error.prepareStackTrace = function (error, sites) {
    if (error !== null && typeof error === "object") {
      try {
        Object.defineProperty(error, "__callSites", { value: sites, configurable: true, enumerable: false });
      } catch {
      }
    }
    if (typeof previous === "function") return previous(error, sites);
    let head;
    try {
      head = String(error);
    } catch {
      head = "Error";
    }
    return head + sites.map((site) => "\n    at " + site).join("");
  };
  // Pure call chains run deeper than V8's default 10 frames.
  if (Error.stackTraceLimit < 100) Error.stackTraceLimit = 100;
}
const __markerIndexCache = new Map();
function __markerIndex(fileName) {
  const text = typeof globalThis.__pureHost?.hostSourceText === "function" ? globalThis.__pureHost?.hostSourceText(fileName) : void 0;
  // Keyed by file name but checked against the text: a host may re-evaluate
  // different code under the same name.
  const cached = __markerIndexCache.get(fileName);
  if (cached !== void 0 && cached.text === text) return cached.index;
  let index = null;
  if (typeof text === "string" && text.indexOf("/*@") >= 0) {
    const lineStarts = [0];
    for (let i = text.indexOf("\n"); i >= 0; i = text.indexOf("\n", i + 1)) lineStarts.push(i + 1);
    const calls = [];
    const definitions = new Map();
    // The bodies of lambdas written in place, in order: each knows the one it is in.
    const bodies = [];
    let body;
    const marker = /\/\*@(?:(fn|lambda) (.+?):(\d+):(\d+)(?: (\S+))?|(inline)|\((\d+):(\d+)(?: (.+?))?|(\))|(\d+):(\d+))\*\//g;
    for (let m; (m = marker.exec(text)) !== null;) {
      const end = m.index + m[0].length;
      if (m[1] !== void 0) definitions.set(end, { kind: m[1], sourceId: m[2], line: m[3], column: m[4], name: m[5] });
      else if (m[6] !== void 0) definitions.set(end, { kind: m[6] });
      else if (m[7] !== void 0) bodies.push(body = { start: end, end: Infinity, line: m[7], column: m[8], sourceId: m[9], within: body });
      else if (m[10] !== void 0) {
        if (body !== void 0) {
          body.end = m.index;
          body = body.within;
        }
      } else calls.push({ at: end, line: m[11], column: m[12], body });
    }
    index = { lineStarts, calls, definitions, bodies };
  }
  __markerIndexCache.set(fileName, { text, index });
  return index;
}
// The last of `items`, sorted by `key`, at `position` or before it: its index, -1 when there is none.
function __lastBefore(items, key, position) {
  let lo = 0, hi = items.length - 1, best = -1;
  while (lo <= hi) {
    const mid = lo + hi >> 1;
    if (items[mid][key] <= position) {
      best = mid;
      lo = mid + 1;
    } else {
      hi = mid - 1;
    }
  }
  return best;
}
// The bodies of lambdas written in place `position` is in, innermost first, within the function starting at `enclosing`.
function __bodiesAt(index, position, enclosing) {
  const within = [];
  for (let body = index.bodies[__lastBefore(index.bodies, "start", position)]; body !== void 0 && body.start >= enclosing; body = body.within) {
    if (position < body.end) within.push(body);
  }
  return within;
}
function __pureStackFrames(error) {
  if (error === null || typeof error !== "object") return [];
  try {
    void error.stack;
  } catch {
    return [];
  }
  const sites = error.__callSites;
  if (!Array.isArray(sites)) return [];
  const frames = [];
  // Where the function of the next call site is, when the last one was a function of the translator's written in it.
  let place;
  for (const site of sites) {
    if (typeof site.getEnclosingLineNumber !== "function") break;
    const known = place;
    place = void 0;
    // A script evaluated in a browser has no file name, but the name its source gives it (sourceURL).
    const file = site.getFileName() ?? site.getScriptNameOrSourceURL?.();
    const index = file ? __markerIndex(file) : null;
    if (index === null) continue;
    const offset = (line, column) => index.lineStarts[line - 1] + column - 1;
    const enclosing = offset(site.getEnclosingLineNumber(), site.getEnclosingColumnNumber());
    const definition = index.definitions.get(enclosing);
    if (definition === void 0) continue;
    const position = offset(site.getLineNumber(), site.getColumnNumber());
    const bodies = __bodiesAt(index, position, enclosing);
    // The nearest call before the position, not one of a lambda written in place that ended before it.
    let nearest = __lastBefore(index.calls, "at", position);
    while (nearest >= 0 && index.calls[nearest].at >= enclosing && index.calls[nearest].body !== void 0
        && index.calls[nearest].body.start >= enclosing && !bodies.includes(index.calls[nearest].body)) nearest--;
    const call = nearest >= 0 && index.calls[nearest].at >= enclosing ? index.calls[nearest] : void 0;
    // A constraint: what it runs is in its own file, and the function checking it has its own position.
    const constraint = bodies.find((body) => body.sourceId !== void 0);
    const places = [known ?? call, ...bodies.filter((body) => body !== constraint), ...(constraint === void 0 ? [] : [void 0])];
    const outer = places.pop();
    if (definition.kind === "inline") {
      frames.push(...places.map((at) => ({ name: "lambda", at: at ?? constraint, sourceId: constraint?.sourceId })));
      place = outer;
      continue;
    }
    frames.push(...places.map((at) => ({ name: "lambda", at })), { name: definition.kind === "fn" ? definition.name : "lambda", at: outer ?? definition });
    frames.forEach((frame) => frame.sourceId ??= definition.sourceId);
  }
  return frames.map(({ name, sourceId, at }) => name + (sourceId === void 0 ? "" : " (" + sourceId + ":" + at.line + "c" + at.column + ")"));
}
function __pureStackTrace(error) {
  const frames = __pureStackFrames(error);
  return frames.length === 0 ? "" : "\nPure stack trace:" + frames.map((frame) => "\n    at " + frame).join("");
}
function __assertEq(expected, actual) {
  if (__eq(expected, actual)) return true;
  throw new Error("expected " + __json(expected) + ", got " + __json(actual));
}
function __assertSize(coll, n) {
  const len = Array.isArray(coll) ? coll.length : 1;
  if (__eq(len, n)) return true;
  throw new Error("assertSize failed");
}
// compare(a, b) gives a Pure Integer: a bigint, as every Integer is.
function __compare(a, b) {
  return BigInt(__compareNumber(a, b));
}
// `a < b`, `a <= b` of two numbers of any kind: JavaScript's operators compare a Decimal (a Big) as text.
function __lessThan(a, b) {
  return a instanceof Big || b instanceof Big ? __dec(a).cmp(__dec(b)) < 0 : a < b;
}
function __lessThanEqual(a, b) {
  return a instanceof Big || b instanceof Big ? __dec(a).cmp(__dec(b)) <= 0 : a <= b;
}
function __compareNumber(a, b) {
  const rank = (x) => {
    if (x === null || x === void 0) return 0;
    if (typeof x === "boolean") return 1;
    if (typeof x === "number" || typeof x === "bigint" || x instanceof Big) return 2;
    if (x instanceof Date) return 3;
    if (typeof x === "string") return 4;
    return 5;
  };
  const ra = rank(a), rb = rank(b);
  if (ra !== rb) return ra < rb ? -1 : 1;
  if (a instanceof Big || b instanceof Big) return __dec(a).cmp(__dec(b));
  if (a instanceof Date && b instanceof Date) {
    const ta = a.getTime(), tb = b.getTime();
    if (ta !== tb) return ta < tb ? -1 : 1;
    const fa = a.__fmt, fb = b.__fmt;
    if (fa !== void 0 && fb !== void 0 && fa !== fb) return fa < fb ? -1 : 1;
    return 0;
  }
  // Values of an enumeration order by name.
  const [x, y] = ra === 5 && __isEnumValue(a, a.classifierGenericType) && __isEnumValue(b, b.classifierGenericType) ? [a.name, b.name] : [a, b];
  return x < y ? -1 : x > y ? 1 : 0;
}
function __num(x) {
  return x instanceof Big ? Number(x.toString()) : typeof x === "bigint" ? Number(x) : x;
}
function __json(v) {
  const seen = /* @__PURE__ */ new WeakSet();
  return JSON.stringify(v, (_k, val) => {
    if (typeof val === "bigint") return val.toString();
    if (val instanceof Big) return val.toString();
    if (val !== null && typeof val === "object") {
      if (seen.has(val)) return "[Circular]";
      seen.add(val);
    }
    return val;
  });
}
function __bi(x) {
  return typeof x === "bigint" ? x : BigInt(Math.trunc(Number(x)));
}
function __add(a, b) {
  if (a instanceof Big || b instanceof Big) return __decPlus(a, b);
  if (typeof a === "bigint" && typeof b === "bigint") return BigInt.asIntN(64, a + b); // an Integer has 64 bits
  if (typeof a === "string" || typeof b === "string") return a + b;
  return __num(a) + __num(b);
}
function __sub(a, b) {
  return a instanceof Big || b instanceof Big ? __decMinus(a, b) : typeof a === "bigint" && typeof b === "bigint" ? BigInt.asIntN(64, a - b) : __num(a) - __num(b);
}
function __neg(a) {
  return a instanceof Big ? __scaled(a.neg(), __scaleOf(a)) : typeof a === "bigint" ? BigInt.asIntN(64, -a) : -a;
}
function __mul(a, b) {
  return a instanceof Big || b instanceof Big ? __decTimes(a, b) : typeof a === "bigint" && typeof b === "bigint" ? BigInt.asIntN(64, a * b) : __num(a) * __num(b);
}
// The divisor, when it is not zero: only a Float has a result for that.
function __nonZero(dividend, divisor) {
  if (divisor instanceof Big ? divisor.eq(0) : divisor == 0) throw new Error("Cannot divide " + __toString(dividend) + " by zero");
  return divisor;
}
function __rem(a, b) {
  __nonZero(a, b);
  return a instanceof Big || b instanceof Big ? __dec(a).mod(__dec(b)) : typeof a === "bigint" && typeof b === "bigint" ? a % b : __num(a) % __num(b);
}
function __mod(a, b) {
  // Never negative, whatever the signs.
  const rem = a % __nonZero(a, b);
  return rem < 0n ? rem + (b < 0n ? -b : b) : rem;
}
function __div(a, b) {
  return __num(a) / __num(b);
}
function __divScale(a, b, scale) {
  return __scaled(__dec(a).div(__nonZero(a, __dec(b))).round(Number(scale), 1), Number(scale));
}
function __abs(x) {
  return x instanceof Big ? __scaled(x.abs(), __scaleOf(x)) : typeof x === "bigint" ? x < 0n ? BigInt.asIntN(64, -x) : x : Math.abs(x);
}
function __sign(x) {
  return x > 0 ? 1n : x < 0 ? -1n : 0n;
}
function __pow(a, b) {
  return Math.pow(__num(a), __num(b));
}
function __sqrtN(x) {
  return Math.sqrt(__num(x));
}
// A whole number as an Integer: beyond 64 bits the largest one or the smallest, and 0 for a NaN, as on the other hosts.
function __toInteger(n) {
  if (Number.isNaN(n)) return 0n;
  if (!(n < 2 ** 63)) return __INTEGER_MAX;
  return n > -(2 ** 63) ? BigInt(n) : __INTEGER_MIN;
}
// To the nearest, a half to the even one.
function __roundEven(n) {
  const down = Math.floor(n), rest = n - down;
  return rest > 0.5 || (rest === 0.5 && down % 2 !== 0) ? down + 1 : down;
}
function __round1(x) {
  return typeof x === "bigint" ? x : x instanceof Big ? BigInt(x.round(0).toFixed(0)) : __toInteger(__roundEven(x));
}
function __round2(x, scale) {
  return x instanceof Big ? __scaled(x.round(Number(scale), 1), Number(scale)) : Number(__dec(x).round(Number(scale), 1).toString()); // a half away from zero
}
function __floorI(x) {
  return typeof x === "bigint" ? x : __toInteger(Math.floor(__num(x)));
}
function __ceilI(x) {
  return typeof x === "bigint" ? x : __toInteger(Math.ceil(__num(x)));
}
function __sumColl(c) {
  const a = __asArr(c);
  return a.reduce((x, y) => __add(x, y), a.some((v) => typeof v === "bigint") ? 0n : 0);
}
function __avgColl(c) {
  const a = __asArr(c);
  return a.reduce((x, y) => Number(x) + Number(y), 0) / a.length;
}
function __eq(a, b) {
  if (a === b) return true;
  // What is compared most, before any other question: two strings, and two elements, which are the one their path names.
  if (typeof a === "string" && typeof b === "string") return false;
  if (typeof a === "object" && typeof b === "object" && a !== null && b !== null) {
    const path = a.__purePath;
    if (typeof path === "string" && typeof b.__purePath === "string") return path === b.__purePath;
  }
  // An AtomicValue compares as the value it wraps (Truffle EqualNode's
  // normalizeForEquals): a ValueSpecification lifted out of an
  // expressionSequence equals the literal it holds.
  a = __unwrapAtomicValue(a);
  b = __unwrapAtomicValue(b);
  if (a === b) return true;
  const aEmpty = a === void 0 || a === null || Array.isArray(a) && a.length === 0;
  const bEmpty = b === void 0 || b === null || Array.isArray(b) && b.length === 0;
  if (aEmpty || bEmpty) return aEmpty && bEmpty;
  if (a instanceof Date && b instanceof Date) {
    if (a.__fmt !== void 0 && b.__fmt !== void 0) return a.__fmt === b.__fmt;
    return a.getTime() === b.getTime();
  }
  if (a instanceof Date || b instanceof Date) return __toString(a) === __toString(b);
  if (Array.isArray(a) || Array.isArray(b)) {
    const aa = Array.isArray(a) ? a : [a];
    const bb = Array.isArray(b) ? b : [b];
    if (aa.length !== bb.length) return false;
    for (let i = 0; i < aa.length; i++) {
      if (!__eq(aa[i], bb[i])) return false;
    }
    return true;
  }
  const aNum = a instanceof Big || typeof a === "number" || typeof a === "bigint";
  const bNum = b instanceof Big || typeof b === "number" || typeof b === "bigint";
  if (aNum && bNum) {
    if (a instanceof Big || b instanceof Big) return __dec(a).eq(__dec(b));
    if (typeof a === "bigint" && typeof b === "bigint") return a === b;
    return Number(a) === Number(b);
  }
  if (aNum || bNum) return false;
  // One function held twice is the function its path names; two lambdas are equal only as one value.
  if (typeof a === "function" && typeof b === "function") return typeof a.__purePath === "string" && a.__purePath === b.__purePath && !a.__purePath.includes("$lambda/");
  if (typeof a !== "object" || typeof b !== "object") return false;
  if (a.__variantJson !== void 0 || b.__variantJson !== void 0) {
    if (a.__variantJson === void 0 || b.__variantJson === void 0) return false;
    // Canonical compact serialization doubles as structural equality
    return __variantJsonStr(a.__variantJson) === __variantJsonStr(b.__variantJson);
  }
  if (__isMap(a) || __isMap(b)) {
    if (!__isMap(a) || !__isMap(b)) return false;
    const ea = a.__mapEntries, eb = b.__mapEntries;
    if (ea.length !== eb.length) return false;
    return ea.every(([k, va]) => {
      const got = __mapGet(b, k);
      return got.length > 0 && __eq(va, got[0]);
    });
  }
  const ppA = a.__purePath, ppB = b.__purePath;
  if (typeof ppA === "string" || typeof ppB === "string") return ppA === ppB;
  // Structural object compare, cycle-safe: the graph holds genuinely cyclic
  // instances (e.g. a colSpec RelationType whose classifier typeArgument is
  // its own wrapping GenericType — the JVM's AncestorRef shape), and a
  // key-by-key descent into two DISTINCT objects that each contain such a
  // cycle never terminates (the a === b fast path only covers identity).
  // Coinductive rule: a pair already under comparison is presumed equal —
  // two cyclic structures are equal iff no finite disagreement exists.
  // (Mirrors the JVM, where pureEquals' identity fast-path is what fires in
  // practice; the guard only changes the previously-non-terminating case.)
  let seenB = __EQ_IN_PROGRESS.get(a);
  if (seenB !== undefined && seenB.has(b)) return true;
  if (seenB === undefined) { seenB = new Set(); __EQ_IN_PROGRESS.set(a, seenB); }
  seenB.add(b);
  try {
    const cgtA = a.classifierGenericType, cgtB = b.classifierGenericType;
    // Two values of an enumeration are one value when they have one name and one enumeration: a copy of a value
    // (out of a resolved graph, out of an archive) is that value. Each is classified by its own generic type,
    // so it is the enumerations those name that are compared; a value that names none is told by its name.
    const enumA = __isEnumValue(a, cgtA), enumB = __isEnumValue(b, cgtB);
    if (enumA || enumB) {
      if (!enumA || !enumB || a.name !== b.name) return false;
      const ofA = cgtA && cgtA.type, ofB = cgtB && cgtB.type;
      return ofA == null || ofB == null || __eq(ofA, ofB);
    }
    const eqKeysA = cgtA && cgtA.__equalityKeys, eqKeysB = cgtB && cgtB.__equalityKeys;
    const eqKeys = Array.isArray(eqKeysA) ? eqKeysA : Array.isArray(eqKeysB) ? eqKeysB : void 0;
    if (eqKeys !== void 0) {
      const pa = cgtA && cgtA.type && (cgtA.type.__purePath ?? cgtA.type.path);
      const pb = cgtB && cgtB.type && (cgtB.type.__purePath ?? cgtB.type.path);
      if (pa != null && pb != null && pa !== pb) return false;
      if (eqKeys.length === 0) return a === b;
      for (const k of eqKeys) {
        if (!__eq(a[k], b[k])) return false;
      }
      return true;
    }
    // An instance of a metamodel class is classified by the shared generic type of its class, which carries no
    // keys: no metamodel class declares an <<equality.Key>>, and an instance of a class with none equals itself
    // only. `a` and `b` are two instances here. (The compiler asks whether a type it rebuilt is the one it had.)
    if (__isClassGenericType(cgtA) || __isClassGenericType(cgtB)) return false;
    // What a value is classified as is compared as what it SAYS it is (its own slot, or what its class says:
    // translateClassDecl), not as a key it may or may not own.
    if (!__eq(cgtA, cgtB)) return false;
    const keysOf = (o) => Object.keys(__whole(o)).filter((k) => !k.startsWith("_") && k !== "classifierGenericType" && o[k] !== void 0);
    const ka = keysOf(a);
    const kb = keysOf(b);
    if (ka.length !== kb.length) return false;
    for (const k of ka) {
      if (!__eq(a[k], b[k])) return false;
    }
    return true;
  } finally {
    seenB.delete(b);
  }
}
const __EQ_IN_PROGRESS = new WeakMap();
// Whether `o`, classified by `cgt`, is a value of an enumeration: an instance of Enum, or classified by an
// enumeration (whose global is the object of its values, where a class has a constructor: __newByType).
function __isEnumValue(o, cgt) {
  const Enum = globalThis["platform$pure$metamodel$type$Enum"];
  if (typeof Enum === "function" && o instanceof Enum) return true;
  const t = cgt && cgt.type;
  if (t == null) return false;
  const path = typeof t.__purePath === "string" ? t.__purePath : typeof t.path === "string" ? t.path : void 0;
  const global = typeof path === "string" ? globalThis[path.split("::").join("$")] : void 0;
  if (global != null && typeof global === "object") return true;
  const ofType = t.classifierGenericType && t.classifierGenericType.type;
  return ofType != null && (ofType.__purePath ?? ofType.path) === "platform::pure::metamodel::type::Enumeration";
}
// Whether `cgt` is the generic type every instance of a metamodel class shares (`GenericType_<class>`).
function __isClassGenericType(cgt) {
  return cgt != null && typeof cgt.__purePath === "string" && cgt.__purePath.startsWith("platform::pure::metamodel::type::generics::optimization::GenericType_");
}
function __formatDatePattern(d, pattern) {
  if (!(d instanceof Date)) return __toString(d);
  let offMin = 0, pat = pattern;
  const zm = /^\[([A-Za-z]+)\]/.exec(pattern);
  if (zm !== null) {
    const z = zm[1].toUpperCase();
    const off = { GMT: 0, UTC: 0, EST: -300, EDT: -240, CST: -360, CET: 60, CEST: 120, PST: -480, PDT: -420 };
    offMin = off[z] || 0;
    pat = pattern.slice(zm[0].length);
  }
  const t = new Date(d.getTime() + offMin * 6e4);
  const p2 = (n) => String(n).padStart(2, "0");
  const H = t.getUTCHours(), h12 = (H + 11) % 12 + 1;
  const ao = Math.abs(offMin), offStr = (offMin >= 0 ? "+" : "-") + p2(Math.floor(ao / 60)) + p2(ao % 60);
  const tok = {
    yyyy: String(t.getUTCFullYear()).padStart(4, "0"),
    MM: p2(t.getUTCMonth() + 1),
    dd: p2(t.getUTCDate()),
    HH: p2(H),
    hh: p2(h12),
    h: String(h12),
    mm: p2(t.getUTCMinutes()),
    ss: p2(t.getUTCSeconds()),
    SSS: String(t.getUTCMilliseconds()).padStart(3, "0"),
    a: H < 12 ? "AM" : "PM",
    Z: offStr,
    X: offMin === 0 ? "Z" : offStr
  };
  const keys = ["yyyy", "SSS", "MM", "dd", "HH", "hh", "mm", "ss", "h", "a", "Z", "X"];
  let out = "", i = 0;
  while (i < pat.length) {
    if (pat[i] === '"') {
      const j = pat.indexOf('"', i + 1);
      out += pat.slice(i + 1, j < 0 ? pat.length : j);
      i = j < 0 ? pat.length : j + 1;
      continue;
    }
    const k = keys.find((kk) => pat.startsWith(kk, i));
    if (k !== void 0) {
      out += tok[k];
      i += k.length;
    } else {
      out += pat[i];
      i++;
    }
  }
  return out;
}
// The text with each of its formats replaced by the next value: %s its toString, %r its representation, %d and %05d an
// integer, %f and %.2f a float, %t and %t{pattern} a date, %% the character itself.
function __format(tpl, args) {
  const values = __asArr(args);
  let used = 0;
  return tpl.replace(/%(?:(%|[srdf])|(t)(?:\{([^}]*)\})?|0([0-9]+)d|\.([0-9]+)f|([^]))/g, (text, kind, date, pattern, digits, decimals, other) => {
    if (kind === "%") return "%";
    if (other !== void 0) throw new Error("%" + other + ' is not a format, in "' + tpl + '"');
    if (used >= values.length) throw new Error('Too few arguments passed to format function. Format expression "' + tpl + '", number of arguments [' + values.length + "]");
    const v = values[used++];
    if (date !== void 0) return pattern !== void 0 ? __formatDatePattern(v, pattern) : __toString(v);
    if (kind === "s") return __toString(v);
    if (kind === "r") return __toRepresentation(v);
    if (typeof v !== "number" && typeof v !== "bigint" && !(v instanceof Big)) throw new Error(text + " takes a number, got " + __toString(v));
    return kind === "d" || digits !== void 0 ? __formatInteger(v, Number(digits ?? 0)) : __formatFloat(Number(v), decimals);
  });
}
function __formatInteger(v, digits) {
  const n = typeof v === "bigint" ? v : BigInt(Math.trunc(Number(v)));
  return (n < 0n ? "-" : "") + (n < 0n ? -n : n).toString().padStart(digits, "0");
}
// To so many decimals, a half rounded down; as toString prints it without.
function __formatFloat(n, decimals) {
  if (decimals === void 0 || !isFinite(n)) return __floatStr1(n);
  const places = Number(decimals), exact = new Big(n), down = exact.round(places, 0);
  const beyondHalf = exact.minus(down).abs().times(new Big(10).pow(places)).gt(0.5);
  const text = (beyondHalf ? exact.round(places, 3) : down).toFixed(places);
  return Number(text) === 0 ? text.replace("-", "") : text;
}
function __toRepresentation(v) {
  if (v instanceof Big) return v.toString() + "D";
  if (typeof v === "string") {
    let out = "";
    for (let i = 0; i < v.length; i++) {
      const ch = v.charAt(i);
      if (ch === "\\") out += "\\\\";
      else if (ch === "'") out += "\\'";
      else if (ch === "\n") out += "\\n";
      else if (ch === "	") out += "\\t";
      else if (ch === "\r") out += "\\r";
      else out += ch;
    }
    return "'" + out + "'";
  }
  if (v === void 0 || v === null) return "";
  if (v instanceof Date) return "%" + __toString(v);
  if (Array.isArray(v)) return "[" + v.map(__toRepresentation).join(", ") + "]";
  if ((typeof v === "object" || typeof v === "function") && typeof v.__purePath === "string") return v.__purePath;
  if (typeof v === "object") return __toString(v);
  return String(v);
}
function __floatStr(v) {
  return Array.isArray(v) ? v.map(__floatStr1) : __floatStr1(v);
}
function __floatStr1(n) {
  if (typeof n !== "number" || !isFinite(n)) return String(n);
  const s = String(n);
  const plain = /[eE]/.test(s) ? __expandExp(s) : s;
  return plain.includes(".") ? plain : plain + ".0";
}
function __expandExp(s) {
  const m = /^(-?)(\d+)(?:\.(\d+))?[eE]([+-]?\d+)$/.exec(s);
  if (m === null) return s;
  const sign = m[1], digits = m[2] + (m[3] || ""), exp = parseInt(m[4], 10);
  const point = m[2].length + exp;
  let out;
  if (point <= 0) out = "0." + "0".repeat(-point) + digits;
  else if (point >= digits.length) out = digits + "0".repeat(point - digits.length) + ".0";
  else out = digits.slice(0, point) + "." + digits.slice(point);
  if (out.includes(".")) out = out.replace(/(\.\d*?)0+$/, "$1").replace(/\.$/, ".0");
  return sign + out;
}
// The error is raised, says 'expected', and at this line and column when given: those of the first frame of its trace.
function __assertError(thunk, expected, line, column) {
  try {
    thunk();
  } catch (e) {
    let msg = String(e && e.message ? e.message : e);
    // Truffle and bootstrap match against the message WITH its Pure stack
    // trace, so cross-engine tests can pin frames; append it the same way.
    if (msg.indexOf("\nPure stack trace:") < 0) msg += __pureStackTrace(e);
    if (!msg.includes(String(expected))) throw new Error("assertError: expected " + String(expected) + " in " + msg);
    const [wantedLine, wantedColumn] = [line, column].map((v) => __asArr(v)[0]);
    const at = /\nPure stack trace:\n    at [^\n]*:(\d+)c(\d+)\)(?:\n|$)/.exec(msg) ?? [];
    const misplaced = [[wantedLine, at[1]], [wantedColumn, at[2]]].some(([wanted, actual]) => wanted !== undefined && wanted !== null && String(wanted) !== actual);
    if (misplaced) throw new Error("assertError: expected the error at line " + (wantedLine ?? "any") + " column " + (wantedColumn ?? "any") + " in " + msg);
    return true;
  }
  throw new Error("assertError: expected exception was not thrown");
}
function __chunk(coll, n) {
  const N = Number(n);
  if (N < 1) throw new Error("chunk size must be at least 1, got " + N);
  const out = [];
  for (let i = 0; i < coll.length; i += N) out.push(coll.slice(i, i + N));
  return out;
}
// platform::pure::functions::binary — byte-level primitives backing binary
// serialization (the self-hosted PDB writer). Pure Integer is a bigint, so
// each returned byte is a bigint 0n..255n; byte-identity with the JVM
// implementations is the PCT contract.
function __intToLeBytes(value, width) {
  // BigInt bitwise ops emulate two's complement, so negatives come out right.
  const w = Number(width);
  let v = BigInt(value);
  const out = new Uint8Array(w);
  for (let i = 0; i < w; i++) {
    out[i] = Number(v & 0xFFn);
    v >>= 8n;
  }
  return out;
}
function __floatToLeBytes(value) {
  const buf = new ArrayBuffer(8);
  new DataView(buf).setFloat64(0, Number(value), true);
  return new Uint8Array(buf);
}
// UTF-8 codecs: TextEncoder/TextDecoder when the host provides them (Node,
// browsers), else a hand-rolled fallback — a bare ECMAScript host ships neither,
// since TextEncoder/TextDecoder are WHATWG web APIs, not ECMAScript ones. The
// fallback assumes well-formed input (Pure strings encode; the JVM writer
// produces valid UTF-8 to decode), which is all the runtime ever feeds it.
function __utf8Encode(s) {
  const out = [];
  for (const ch of s) { // for..of iterates by code point (surrogate pairs join)
    const cp = ch.codePointAt(0);
    if (cp < 0x80) out.push(cp);
    else if (cp < 0x800) out.push(0xc0 | (cp >> 6), 0x80 | (cp & 0x3f));
    else if (cp < 0x10000) out.push(0xe0 | (cp >> 12), 0x80 | ((cp >> 6) & 0x3f), 0x80 | (cp & 0x3f));
    else out.push(0xf0 | (cp >> 18), 0x80 | ((cp >> 12) & 0x3f), 0x80 | ((cp >> 6) & 0x3f), 0x80 | (cp & 0x3f));
  }
  return out;
}
function __utf8Decode(u8) {
  let out = "";
  for (let i = 0; i < u8.length; ) {
    const b0 = u8[i++];
    let cp;
    if (b0 < 0x80) cp = b0;
    else if ((b0 & 0xe0) === 0xc0) cp = ((b0 & 0x1f) << 6) | (u8[i++] & 0x3f);
    else if ((b0 & 0xf0) === 0xe0) cp = ((b0 & 0x0f) << 12) | ((u8[i++] & 0x3f) << 6) | (u8[i++] & 0x3f);
    else cp = ((b0 & 0x07) << 18) | ((u8[i++] & 0x3f) << 12) | ((u8[i++] & 0x3f) << 6) | (u8[i++] & 0x3f);
    out += String.fromCodePoint(cp);
  }
  return out;
}
// The `Binary` primitive is a Uint8Array. A binary literal carries its hex
// text on the AtomicValue (so it round-trips through a .pdb unchanged) and is
// decoded here, once, when the translated code is emitted — at run time a
// Binary is always a Uint8Array, never the hex text.
function __pbinary(hex) {
  const n = hex.length;
  if (n & 1) throw new Error("Binary literal must have an even number of hex digits: 0x" + hex);
  const out = new Uint8Array(n / 2);
  for (let i = 0; i < out.length; i++) {
    const b = parseInt(hex.substr(2 * i, 2), 16);
    if (Number.isNaN(b)) throw new Error("Not a hex digit in a Binary literal: 0x" + hex);
    out[i] = b;
  }
  return out;
}
// JavaScript reads undefined past the end of a Binary: the range is checked, as binarySlice does.
function __checkBinaryRange(name, b, from, length) {
  if (from < 0 || length < 0 || from + length > b.length) {
    throw new Error(name + " [" + from + ", " + (from + length) + ") out of bounds for a Binary of " + b.length + " byte(s)");
  }
}
function __binaryLeUInt(b, pos, width) {
  const p = Number(pos), w = Number(width);
  __checkBinaryRange("binaryLeUInt", b, p, w);
  let acc = 0n;
  for (let i = w - 1; i >= 0; i--) acc = acc * 256n + BigInt(b[p + i]);
  return acc;
}
function __binaryLeInt(b, pos, width) {
  const p = Number(pos), w = Number(width);
  if (w === 0) return 0n;
  __checkBinaryRange("binaryLeInt", b, p, w);
  const top = b[p + w - 1];
  let acc = BigInt(top >= 128 ? top - 256 : top);
  for (let i = w - 2; i >= 0; i--) acc = acc * 256n + BigInt(b[p + i]);
  return acc;
}
function __binaryUtf8(b, pos, length) {
  const p = Number(pos), n = Number(length);
  __checkBinaryRange("binaryUtf8", b, p, n);
  const view = b.subarray(p, p + n);
  return typeof TextDecoder !== "undefined" ? new TextDecoder().decode(view) : __utf8Decode(view);
}
function __binarySlice(b, from, to) {
  if (!(b instanceof Uint8Array)) throw new Error("binarySlice expects a Binary (Uint8Array)");
  const f = Number(from), t = Number(to);
  if (f < 0 || t > b.length || f > t) {
    throw new Error("binarySlice [" + f + ", " + t + ") out of bounds for a Binary of " + b.length + " byte(s)");
  }
  return b.slice(f, t);
}
function __binaryConcat(parts) {
  const list = parts instanceof Uint8Array ? [parts] : __asArr(parts);
  let total = 0;
  for (const p of list) total += p.length;
  const out = new Uint8Array(total);
  let at = 0;
  for (const p of list) { out.set(p, at); at += p.length; }
  return out;
}
function __binaryZeros(n) {
  const c = Number(n);
  if (c < 0) throw new Error("binaryZeros expects a non-negative count, got " + c);
  return new Uint8Array(c);
}
// Raw DEFLATE, by the zlib of Node. A browser has no compressor to call and wait for (CompressionStream is asynchronous):
// there it is __deflate, which compresses less than zlib, its codes being the fixed ones.
function __binaryCompress(b) {
  if (!(b instanceof Uint8Array)) throw new Error("binaryCompress expects a Binary (Uint8Array)");
  const zlib = globalThis.process?.getBuiltinModule?.("node:zlib");
  return zlib ? new Uint8Array(zlib.deflateRawSync(b)) : __deflate(b);
}
function __deflate(b) {
  const fixed = __deflateFixed(b), stored = __deflateStored(b);
  return fixed.length <= stored.length ? fixed : stored;
}
// The fixed codes of RFC 1951 (3.2.6), bits reversed, as a Huffman code is written from its first bit; and the first
// length and distance of each of their codes, with the number of bits that follow it.
let __fixedCodes = null;
function __deflateCodes() {
  const reversed = (code, bits) => Array.from({ length: bits }).reduce((r, _, i) => r | (code >> i & 1) << (bits - 1 - i), 0);
  const symbol = (s) => (s < 144 ? [0x30 + s, 8] : s < 256 ? [0x190 + s - 144, 9] : s < 280 ? [s - 256, 7] : [0xc0 + s - 280, 8]);
  const ranges = (first, extras) => extras.reduce(({ at, all }, extra) => ({ at: at + (1 << extra), all: [...all, { base: at, extra }] }), { at: first, all: [] }).all;
  // The code of each value: the last whose first value is not above it.
  const codeOf = (codes, size) => codes.reduce((table, { base }, code) => table.fill(code, base), new Uint8Array(size));
  const lengths = [...ranges(3, Array.from({ length: 28 }, (_, i) => (i < 8 ? 0 : (i >> 2) - 1))), { base: 258, extra: 0 }];
  const distances = ranges(1, Array.from({ length: 30 }, (_, i) => (i < 4 ? 0 : (i >> 1) - 1)));
  return {
    symbols: Array.from({ length: 288 }, (_, s) => symbol(s)).map(([code, bits]) => ({ code: reversed(code, bits), bits })),
    distanceSymbols: distances.map((_, code) => reversed(code, 5)),
    lengths, distances, lengthCode: codeOf(lengths, 259), distanceCode: codeOf(distances, 32769)
  };
}
// One block of the fixed codes: at each position the longest earlier occurrence, at most 32768 bytes back, of what
// follows, or the byte itself. Positions are found by the hash of their three bytes, the nearest first, 64 at most.
function __deflateFixed(b) {
  const { symbols, distanceSymbols, lengths, distances, lengthCode, distanceCode } = __fixedCodes ??= __deflateCodes();
  // A byte takes nine bits at most, and a match less than its bytes would.
  const out = new Uint8Array(Math.ceil((b.length * 9 + 10) / 8));
  let size = 0, held = 0, count = 0;
  const write = (value, bits) => {
    held |= value << count;
    count += bits;
    while (count >= 8) {
      out[size++] = held & 0xff;
      held >>>= 8;
      count -= 8;
    }
  };
  const writeSymbol = (s) => write(symbols[s].code, symbols[s].bits);
  const window = 32768, head = new Int32Array(window).fill(-1), previous = new Int32Array(window);
  const hash = (i) => ((b[i] << 10) ^ (b[i + 1] << 5) ^ b[i + 2]) & (window - 1);
  const remember = (i) => {
    if (i + 2 >= b.length) return;
    const h = hash(i);
    previous[i & (window - 1)] = head[h];
    head[h] = i;
  };
  const matching = (from, i, max) => {
    let n = 0;
    while (n < max && b[from + n] === b[i + n]) n++;
    return n;
  };
  write(1, 1);
  write(1, 2);
  for (let i = 0; i < b.length;) {
    const max = Math.min(258, b.length - i);
    let length = 2, distance = 0;
    let from = max >= 3 ? head[hash(i)] : -1;
    for (let tries = 64; tries > 0 && from >= 0 && i - from <= window && length < max; tries--) {
      const n = matching(from, i, max);
      if (n > length) {
        length = n;
        distance = i - from;
      }
      from = previous[from & (window - 1)];
    }
    if (distance === 0) {
      writeSymbol(b[i]);
      length = 1;
    } else {
      const l = lengthCode[length], d = distanceCode[distance];
      writeSymbol(257 + l);
      write(length - lengths[l].base, lengths[l].extra);
      write(distanceSymbols[d], 5);
      write(distance - distances[d].base, distances[d].extra);
    }
    for (const end = i + length; i < end; i++) remember(i);
  }
  writeSymbol(256);
  if (count > 0) out[size++] = held & 0xff;
  return out.slice(0, size);
}
// The bytes as they are, in blocks of at most 65535: whether it is the last one, its length, the complement of its length, its bytes.
function __deflateStored(b) {
  if (b.length === 0) return new Uint8Array([3, 0]);
  const max = 0xffff;
  return __binaryConcat(Array.from({ length: Math.ceil(b.length / max) }, (_, i) => {
    const block = b.subarray(i * max, (i + 1) * max), n = block.length, m = ~n & 0xffff;
    return [new Uint8Array([(i + 1) * max >= b.length ? 1 : 0, n & 0xff, n >> 8, m & 0xff, m >> 8]), block];
  }).flat());
}
// The CRC-32 of zip, by the zlib of Node; in a browser, a byte at a time through the table of the 256 remainders.
function __binaryCrc32(b) {
  if (!(b instanceof Uint8Array)) throw new Error("binaryCrc32 expects a Binary (Uint8Array)");
  const zlib = globalThis.process?.getBuiltinModule?.("node:zlib");
  return BigInt(zlib?.crc32 ? zlib.crc32(b) : __crc32(b));
}
let __crcTable = null;
function __crc32(b) {
  __crcTable ??= Uint32Array.from({ length: 256 }, (_, n) =>
    Array.from({ length: 8 }).reduce((c) => (c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1), n));
  return (b.reduce((c, x) => __crcTable[(c ^ x) & 0xff] ^ (c >>> 8), 0xffffffff) ^ 0xffffffff) >>> 0;
}
function __binaryEquals(a, b) {
  if (!(a instanceof Uint8Array) || !(b instanceof Uint8Array)) return false;
  if (a.length !== b.length) return false;
  for (let i = 0; i < a.length; i++) if (a[i] !== b[i]) return false;
  return true;
}
const __HEX = "0123456789ABCDEF";
function __binaryToHex(b) {
  if (!(b instanceof Uint8Array)) throw new Error("binaryToHex expects a Binary (Uint8Array)");
  let out = "";
  for (let i = 0; i < b.length; i++) out += __HEX[b[i] >> 4] + __HEX[b[i] & 0xf];
  return out;
}
function __binarySize(b) {
  if (!(b instanceof Uint8Array)) {
    throw new Error("binarySize expects a Binary (Uint8Array), got " + (b === null ? "null" : typeof b));
  }
  return BigInt(b.length);
}
// A Byte is a constrained extension of Integer, so it is an ordinary Pure
// Integer (bigint) at run time and feeds arithmetic with no conversion.
// UNSIGNED: 0x8B is 139n.
function __binaryAt(b, i) {
  if (!(b instanceof Uint8Array)) {
    throw new Error("binaryAt expects a Binary (Uint8Array), got " + (b === null ? "null" : typeof b));
  }
  const idx = Number(i);
  if (idx < 0 || idx >= b.length) {
    throw new Error("binaryAt index " + idx + " out of bounds for a Binary of " + b.length + " byte(s)");
  }
  return BigInt(b[idx]);
}
function __stringToUtf8Bytes(s) {
  return typeof TextEncoder !== "undefined" ? new TextEncoder().encode(s) : __utf8Encode(s);
}
function __utf8BytesToString(b) {
  if (!(b instanceof Uint8Array)) throw new Error("utf8BytesToString expects a Binary (Uint8Array)");
  return typeof TextDecoder !== "undefined" ? new TextDecoder().decode(b) : __utf8Decode(b);
}
function __leBytesToFloat(b) {
  if (!(b instanceof Uint8Array)) throw new Error("leBytesToFloat expects a Binary (Uint8Array)");
  if (b.length !== 8) throw new Error("leBytesToFloat expects exactly 8 bytes, got " + b.length);
  return new DataView(b.buffer, b.byteOffset, 8).getFloat64(0, true);
}
// A class's translated qualified properties, read off the generated class itself (`static
// qualifiedProperties`): `{ name, id, eval }` entries, what `__qp` dispatches through. Empty when that
// class is not loaded in this host, or declares none.
//
// This replaced a path-keyed side registry filled by `__registerClass` statements. That registry also
// carried a `properties` list of accessor closures for every class — 346 of them — which nothing
// read: a `<Class>.properties` reflection goes to the pdb, which is authoritative, and a slot read
// goes through the class's own `_<name>()` accessor. Only the qualified properties had to survive,
// because their `eval` is a TRANSLATED BODY no pdb can supply.
function __qpEvalsOf(path) {
  const Cls = globalThis[path.split("::").join("$")];
  return typeof Cls === "function" ? __asArr(Cls.qualifiedProperties) : [];
}
// `<Class>.qualifiedProperties`: the class's QualifiedProperty elements from the pdb — owner,
// parameters and the rest, as reflection reads them — each carrying its translated body as `eval`
// (matched by id, or by name and arity, the receiver counted, for one without an id) so `$qp->eval(...)` runs it. Non-enumerable,
// so the element prints and compares as it is.
function __qpsOf(path) {
  const evals = __qpEvalsOf(path);
  return __asArr(__pureResolve(path).qualifiedProperties).map((q) => {
    if (q === null || typeof q !== "object" || typeof q.eval === "function") return q;
    const entry = evals.find((e) => (e.id !== void 0 && q.id != null ? e.id === q.id : __eq(e.name, q.name) && e.eval.length === __asArr(q.parameters).length));
    if (entry !== void 0) Object.defineProperty(q, "eval", { value: entry.eval, enumerable: false, configurable: true });
    return q;
  });
}
// The property of a class or an association a value holds: a qualified one by its id, another by its name.
function __propertyOf(owner, member, qualified) {
  if (qualified) return __qpsOf(owner).find((q) => __eq(q.id, member));
  const element = __pureResolve(owner);
  return [...__asArr(element.properties), ...__asArr(element.propertiesFromAssociations)].find((p) => __eq(p.name, member));
}
// Qualified-property call dispatched on the receiver's RUNTIME class: the nearest of
// its class and its super types (__linearization)
// declaring the qualified property — `name` is its id (name and parameters, a class holding
// several of one name), or its name for one without an id, then matched at this arity: the eval
// arrow's `.length` counts the receiver plus supplied args — and fall back to the static owner.
// A qualified-property call telling the override that runs which arguments it passed updatable in place (bit i for argument i):
// matched on the arguments alone, the mask passed after them (its parameter is defaulted, so not counted in .length).
function __qpUpdatingInPlace(ownerPath, name, mask, recv, ...rest) {
  return __qp(ownerPath, name, recv, ...rest, new __UpdatableInPlaceMask(mask));
}
class __UpdatableInPlaceMask { constructor(bits) { this.bits = bits; } }
function __qp(ownerPath, name, recv, ...args) {
  // A trailing updatability mask (__qpUpdatingInPlace) is not an argument: it is passed after them, as a number.
  const masked = args.length > 0 && args[args.length - 1] instanceof __UpdatableInPlaceMask;
  const rest = masked ? args.slice(0, -1) : args;
  const tail = masked ? [args[args.length - 1].bits] : [];
  const arity = rest.length + 1;
  const declared = (qps) => __asArr(qps).find((q) => q.id === name || (__eq(q.name, name) && q.eval.length === arity));
  const pathOf = (t) => t && (t.__purePath !== void 0 ? t.__purePath : t.path);
  const cgt = recv !== null && typeof recv === "object" ? __pdo(recv).classifierGenericType : undefined;
  const path = pathOf(cgt && cgt.type);
  const own = typeof path === "string" ? declared(__qpEvalsOf(path)) : void 0;
  if (own !== void 0) return own.eval(recv, ...rest, ...tail);
  if (typeof path === "string" && path !== ownerPath) {
    const inherited = __linearization(path).map((p) => declared(__qpEvalsOf(p))).find((q) => q !== void 0);
    if (inherited !== void 0) return inherited.eval(recv, ...rest, ...tail);
  }
  const fallback = ownerPath ? declared(__qpEvalsOf(ownerPath)) : void 0;
  if (!fallback) throw new Error("qualified property " + name + "/" + (arity - 1) + " not found on " + ownerPath);
  return fallback.eval(recv, ...rest, ...tail);
}
// Reconstruct a GenericTypeAndMultiplicityHolder constant (`@X` literal)
// against the metadata globals: classifier info uses __pureResolve POINTER
// IDENTITIES (the holder class element, the UserDefinedGenericType classifier
// singleton), and the cyclic self-reference (holder.genericType -> its own
// classifierGenericType) is closed imperatively — an object-literal expression
// cannot express the cycle, which is why translatePureValueToTs routes holder
// values here rather than serializing them structurally.
// Host services. The PureRuntime installs ONE global, `globalThis.__pureHost`, holding what the
// host provides (metadata access, native implementations, parsing, source text). These functions
// give translated code and runtime-lib stable names for them; each looks the service up when called.
function __hostService(name) {
  const service = globalThis.__pureHost?.[name];
  if (typeof service !== "function") throw new Error(`${name}: no PureRuntime provides it in this environment`);
  return service;
}
function __metadataSubtypeOf(sub, sup) { return __hostService("metadataSubtypeOf")(sub, sup); }
function __metadataInstanceOf(valuePath, typePath) { return __hostService("metadataInstanceOf")(valuePath, typePath); }
function __metadataPathToElement(path, sep) { return __hostService("metadataPathToElement")(path, sep); }
// [0..1] result: no value or the name, as an array (see __lenientPathToElement).
function __moduleNameOfPath(path) { const name = __hostService("metadataModuleName")(path); return name === null ? [] : [name]; }
function __metadataRead(address, prop) { return __hostService("metadataRead")(address, prop); }
function __metadataInvoke(path, args) { return __hostService("metadataInvoke")(path, args); }
function __findAllTypes() { return __hostService("findAllTypes")(); }
function __findFunctionsByNameAndArity(name, arity) { return __hostService("findFunctionsByNameAndArity")(name, arity); }
function __findFunctionsByName(name) { return __hostService("findFunctionsByName")(name); }
function __pureParseTop(sourceId, content) { return __hostService("pureParseTop")(sourceId, content); }
// platform::pure::functions::meta::antlr natives (the host's AntlrExtension implements them).
function __parseAntlr(...args) { return __hostService("parseAntlr")(...args); }
function __getText(...args) { return __hostService("getText")(...args); }
function __grammarRuleName(...args) { return __hostService("grammarRuleName")(...args); }
function __getChild(...args) { return __hostService("getChild")(...args); }
function __getChildren(...args) { return __hostService("getChildren")(...args); }
function __getTopLevelChildren(...args) { return __hostService("getTopLevelChildren")(...args); }
function __getChildTextAt(...args) { return __hostService("getChildTextAt")(...args); }
function __getTokenText(...args) { return __hostService("getTokenText")(...args); }
function __getTokenTexts(...args) { return __hostService("getTokenTexts")(...args); }
function __hasChild(...args) { return __hostService("hasChild")(...args); }
function __hasToken(...args) { return __hostService("hasToken")(...args); }
function __getStartLine(...args) { return __hostService("getStartLine")(...args); }
function __getSourceId(...args) { return __hostService("getSourceId")(...args); }
function __getStartColumn(...args) { return __hostService("getStartColumn")(...args); }
function __getStopLine(...args) { return __hostService("getStopLine")(...args); }
function __getStopColumn(...args) { return __hostService("getStopColumn")(...args); }
function __stripTripleQuotesDedented(...args) { return __hostService("stripTripleQuotesDedented")(...args); }
function __computeFirstNonNewlineLine(...args) { return __hostService("computeFirstNonNewlineLine")(...args); }
// compileSource(sourceId, content, dependencies) — dynamic compilation is a
// HOST capability (it needs a compiler and a way to make the result
// invokable), so runtime-lib only routes: the standalone JS platform installs
// __hostCompileSource (execution host); environments without one throw.
function __compileSource(file, dependencies) {
  if (typeof globalThis.__pureHost?.hostCompileSource === "function") {
    // In-process hosts return rich objects (>2 keys), which __rewrapStubs
    // passes through. The stub-rewrap path remains for any host that returns a
    // bare {__purePath} addressing the result graph instead.
    return __rewrapStubs(globalThis.__pureHost?.hostCompileSource(file, dependencies));
  }
  throw new Error("compileSource: no host implementation in this environment");
}
// readFile(path) / directoryTree(root) — reading files is a HOST capability as well.
function __readFileBytes(path) {
  if (typeof globalThis.__pureHost?.hostReadFileBytes === "function") return globalThis.__pureHost?.hostReadFileBytes(path);
  throw new Error("readFileBytes: no file system in this environment");
}
// entryNames(archive) / entryBytes(archive, name) — reading the ZIP container a
// .pdb is (archiveRead.pure). A HOST capability: the format stays in Pure, the
// container is whatever zip reader the environment already has.
function __entryNames(archive) {
  if (typeof globalThis.__pureHost?.hostEntryNames === "function") return globalThis.__pureHost?.hostEntryNames(archive);
  throw new Error("entryNames: no archive reader in this environment");
}
function __entryBytes(archive, name) {
  if (typeof globalThis.__pureHost?.hostEntryBytes === "function") return globalThis.__pureHost?.hostEntryBytes(archive, name);
  throw new Error("entryBytes: no archive reader in this environment");
}
function __directoryTree(root) {
  if (typeof globalThis.__pureHost?.hostDirectoryTree === "function") return globalThis.__pureHost?.hostDirectoryTree(root);
  throw new Error("directoryTree: no file system in this environment");
}
// writeFile(path, content) — writing files is a HOST capability: the Node host
// installs __hostWriteFile (FileSystemExtension); environments without a file
// system throw rather than pretend the file was written.
function __writeFile(path, content) {
  if (typeof globalThis.__pureHost?.hostWriteFile === "function") return globalThis.__pureHost?.hostWriteFile(path, content);
  throw new Error("writeFile: no file system in this environment");
}
function __writeFileBytes(path, content) {
  if (typeof globalThis.__pureHost?.hostWriteFileBytes === "function") return globalThis.__pureHost?.hostWriteFileBytes(path, content);
  throw new Error("writeFileBytes: no file system in this environment");
}
// platform::extensions::language::javascript::{compile,execute,drainCompiledSources}
// — evaluating JavaScript is a HOST capability, so runtime-lib only routes. The
// standalone JS platform installs these from src/execution/js-natives.js; an
// environment without them throws rather than silently degrading.
function __jsCompile(source) {
  if (typeof globalThis.__pureHost?.hostJsCompile === "function") return globalThis.__pureHost?.hostJsCompile(source);
  throw new Error("javascript::compile: no host implementation in this environment");
}
function __jsExecute(ctx, fnName, args, pureReturnType, pureMultiplicity, graph) {
  if (typeof globalThis.__pureHost?.hostJsExecute === "function") {
    return __rewrapStubs(globalThis.__pureHost?.hostJsExecute(ctx, fnName, args, pureReturnType, pureMultiplicity, graph));
  }
  throw new Error("javascript::execute: no host implementation in this environment");
}
function __jsDrainCompiledSources() {
  if (typeof globalThis.__pureHost?.hostJsDrainCompiledSources === "function") {
    return globalThis.__pureHost?.hostJsDrainCompiledSources();
  }
  throw new Error("javascript::drainCompiledSources: no host implementation in this environment");
}
// The multiplicity [lower..upper], unbounded when no upper bound is given.
function __multiplicity(lower, upper) {
  const bound = (value) => __newOf("platform$pure$metamodel$multiplicity$MultiplicityValue",
    { value: BigInt(value), classifierGenericType: __newCgt({ type: __pureResolve("platform::pure::metamodel::multiplicity::MultiplicityValue") }) });
  return __newOf("platform$pure$metamodel$multiplicity$UserDefinedAdHocMultiplicity",
    { lowerBound: bound(lower), upperBound: upper === void 0 ? void 0 : bound(upper),
      classifierGenericType: __newCgt({ type: __pureResolve("platform::pure::metamodel::multiplicity::UserDefinedAdHocMultiplicity") }) });
}
// What a multiplicity parameter stands for, bound by `witness`: exactly as many values as it has.
function __multiplicityOf(witness) {
  const count = __asArr(witness).length;
  return __multiplicity(count, count);
}
// An instance of the metamodel's class at `path`.
function __metamodelValue(path, slots) {
  return __newOf(path.split("::").join("$"), { ...slots, classifierGenericType: __pureResolve(`platform::pure::metamodel::type::generics::optimization::GenericType_${path.split("::").join("_")}`) });
}
// A type with its arguments, as a holder holds it.
function __heldType(type, typeArguments, multiplicityArguments = []) {
  const held = __newCgt({ type, classifierGenericType: __pureResolve("platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_type_generics_UserDefinedGenericType") });
  held.typeArguments = typeArguments;
  if (multiplicityArguments.length > 0) held.multiplicityArguments = multiplicityArguments;
  return held;
}
// A relation type whose columns say their type, Column<the relation type, what they hold|how many>: each points back to it, so
// they are told once it is built.
function __withOwnedColumns(relationType) {
  const owner = __heldType(relationType, []);
  __asArr(relationType.columns).forEach((column) => {
    column.classifierGenericType = __heldType(__pureResolve("platform::pure::metamodel::relation::Column"), [owner, column.genericType], [column.multiplicity]);
  });
  return relationType;
}
// `heldTypes`: each of the types that has arguments (`@Map<String, Integer>`), with them.
function __gtmHolder(clsPath, typeArgTypes, multiplicities = [], heldTypes = []) {
  const udgCgt = __pureResolve("platform::pure::metamodel::type::generics::optimization::GenericType_platform_pure_metamodel_type_generics_UserDefinedGenericType");
  const cgt = __newCgt({ type: __pureResolve(clsPath), classifierGenericType: udgCgt });
  cgt.typeArguments = __asArr(typeArgTypes).map((t, i) => heldTypes[i] ?? __newCgt({ type: t, classifierGenericType: udgCgt }));
  if (multiplicities.length > 0) cgt.multiplicityArguments = multiplicities;
  const holder = __newOf(clsPath.split("::").join("$"), { classifierGenericType: cgt });
  holder.genericType = cgt; // self-reference: the holder is described by its own CGT
  return holder;
}
function __pair(first, second) {
  // Same shape the translated pair() ctor emits — including __equalityKeys,
  // so __eq compares by first/second even against a constant-folded bare
  // `{first, second}` literal (the translator emits those for pair(...) in
  // expected-value positions).
  //
  // The two type arguments are UNKNOWN but still GenericTypeValues: a Pair's element types are not
  // tracked here, and `[{}, {}]` placeholders answered no accessor — `$gtv.typeArguments` on one of
  // them is `gtv._typeArguments()`, which is how the zip tests failed.
  return __newOf("platform$pure$functions$collection$Pair", { first, second, classifierGenericType: __newCgt({ type: __pureResolve("platform::pure::functions::collection::Pair"), typeArguments: [__newCgt({}), __newCgt({})], __equalityKeys: ["first", "second"] }) });
}
function __zip(a, b) {
  const A = __asArr(a), B = __asArr(b);
  const n = Math.min(A.length, B.length);
  const out = [];
  for (let i = 0; i < n; i++) out.push(__pair(A[i], B[i]));
  return out;
}
function __slice(coll, low, high) {
  const a = __asArr(coll);
  const lo = Math.max(0, Math.min(Number(low), a.length));
  const hi = Math.max(lo, Math.min(Number(high), a.length));
  return a.slice(lo, hi);
}
function __firstNonEmpty(thunks) {
  // Returns the first non-empty result ([0..1]/[*], always an array). Thunks
  // yield arrays under the [0..1]=array convention.
  for (const t of thunks ?? []) {
    const v = t();
    if (v === void 0 || v === null) continue;
    if (Array.isArray(v) && v.length === 0) continue;
    return v;
  }
  return [];
}
// memoize(f, args...) — `f->eval(args...)`, computed once per execution for a given function (by its
// `address`, the Pure function, so every host keys a call the same way) and arguments: objects by
// identity, primitives by value, a collection element by element. A failing call caches nothing; a
// call that needs its own result is an error. See lang/eval/memoize.pure.
const __memo = new Map();
const __memoizing = new Set();
const __memoIds = new WeakMap();
let __memoNextId = 0;
let __executionDepth = 0;
function __beginExecution() { __executionDepth++; }
function __endExecution() {
  if (--__executionDepth <= 0) {
    __executionDepth = 0;
    __memo.clear();
    __memoizing.clear();
    __memoLongKeys.clear();
    __memoFrozenKeys = new WeakMap();
  }
}
// The key of an argument. That of a long collection is a number for what it holds, and a frozen one, which nothing
// changes, is looked at once: the compiler gives every loaded type.
const __memoLongKeys = new Map();
let __memoFrozenKeys = new WeakMap();
function __memoArgumentKey(argument) {
  const values = __asArr(argument);
  if (values.length <= 16) return values.map(__memoElementKey);
  const known = __memoFrozenKeys.get(values);
  if (known !== void 0) return known;
  const content = JSON.stringify(values.map(__memoElementKey));
  if (!__memoLongKeys.has(content)) __memoLongKeys.set(content, __memoLongKeys.size);
  const key = __memoLongKeys.get(content);
  if (Object.isFrozen(values)) __memoFrozenKeys.set(values, key);
  return key;
}
function __memoElementKey(v) {
  if (v === null || v === void 0) return "u";
  if (typeof v === "bigint") return "i" + v;
  if (typeof v === "number") return "f" + v;
  if (typeof v === "string") return "s" + JSON.stringify(v);
  if (typeof v === "boolean") return "b" + v;
  if (v instanceof Big) return "d" + v.toString();
  if (v instanceof Date) return "t" + __toString(v);
  if (v instanceof Uint8Array) return "x" + Array.from(v, (b) => b.toString(16).padStart(2, "0")).join("");
  // An element, or a function named as a value: the one its path names (__is). A lambda is its own.
  const path = v.__purePath;
  if (typeof path === "string" && !v.__isCopy && !path.includes("$lambda/")) return "p" + JSON.stringify(path);
  let id = __memoIds.get(v);
  if (id === void 0) {
    id = __memoNextId++;
    __memoIds.set(v, id);
  }
  return "o" + id;
}
function __memoize(fn, ...args) {
  const address = __metadataInvoke("platform::pure::functions::meta::address_AddressableElement_1__String_1_", [fn]);
  const key = JSON.stringify([address, args.map(__memoArgumentKey)]);
  if (__memo.has(key)) return __memo.get(key);
  if (__memoizing.has(key)) throw new Error("memoize cycle: " + address + " is already being computed for these arguments");
  __memoizing.add(key);
  try {
    const result = __eval(fn, ...args);
    __memo.set(key, result);
    return result;
  } finally {
    __memoizing.delete(key);
  }
}
// A property's default value, read on an object that never set it (the translator's prototype getter):
// `compute` called with the object on the first read, then kept beside it, so every read is the same collection
// (is.pure). Not stored on the object: rawEvalProperty sees only what was set, and a copy computes its own. A default
// that needs its own value is an error.
const __computingDefaults = new WeakMap();
const __keptDefaults = new WeakMap();
function __default(obj, classPath, name, compute) {
  const kept = __keptDefaults.get(obj);
  if (kept !== void 0 && kept.has(name)) return kept.get(name);
  let computing = __computingDefaults.get(obj);
  if (computing === void 0) {
    computing = new Set();
    __computingDefaults.set(obj, computing);
  }
  if (computing.has(name)) throw new Error("default value cycle: " + classPath + "." + name + " is already being computed for this object");
  computing.add(name);
  try {
    const value = compute(obj);
    let byName = __keptDefaults.get(obj);
    if (byName === void 0) {
      byName = new Map();
      __keptDefaults.set(obj, byName);
    }
    byName.set(name, value);
    return value;
  } finally {
    computing.delete(name);
  }
}
// rawEvalProperty(property, object): what the object holds — an own field — never the default a read
// computes through the class's prototype getter (see __default).
function __rawEvalProperty(property, object) {
  const name = __pdo(property).name;
  const o = __pdo(object);
  if (o === null || o === void 0 || typeof o !== "object") return [];
  __holds(o, name);
  const own = Object.getOwnPropertyDescriptor(o, name);
  if (own !== void 0 && own.get !== void 0) return []; // a getter override's (see __readThroughOverride)
  if (own !== void 0) return o[name] === void 0 ? [] : __held(o[name]);
  for (let p = Object.getPrototypeOf(o); p !== null; p = Object.getPrototypeOf(p)) {
    const d = Object.getOwnPropertyDescriptor(p, name);
    if (d !== void 0) return typeof d.get === "function" ? [] : (o[name] === void 0 ? [] : o[name]);
  }
  return o[name] === void 0 ? [] : o[name];
}
// A value set on a property that has a default: an own field, which shadows the prototype getter.
function __defineOwn(obj, name, value) {
  Object.defineProperty(obj, name, { value, writable: true, enumerable: true, configurable: true });
}
function __tryEval(thunk) {
  try {
    return __newOf("platform$pure$functions$lang$TryResult", {
      value: thunk(),
      failure: void 0,
      classifierGenericType: __newCgt({ type: __pureResolve("platform::pure::functions::lang::TryResult") })
    });
  } catch (e) {
    const msg = e && e.message !== void 0 ? String(e.message) : String(e);
    // Pure frames when the generated code carries position markers (Truffle's
    // PureStackFormatter.frames); otherwise the host's JavaScript frames.
    let frames = __pureStackFrames(e);
    const rawStack = frames.length === 0 && e && typeof e.stack === "string" ? e.stack : void 0;
    if (rawStack) {
      const lines = rawStack.split("\n").map((s) => s.trim()).filter((s) => s.length > 0);
      frames = lines.filter((s) => s.startsWith("at ") || s.includes("@"));
      if (frames.length === 0 && lines.length > 0) frames = lines;
    }
    return __newOf("platform$pure$functions$lang$TryResult", {
      value: void 0,
      failure: __newOf("platform$pure$functions$lang$Error", {
        message: msg,
        stack: frames,
        classifierGenericType: __newCgt({ type: __pureResolve("platform::pure::functions::lang::Error") })
      }),
      classifierGenericType: __newCgt({ type: __pureResolve("platform::pure::functions::lang::TryResult") })
    });
  }
}
// The native removeDuplicates(coll, key, eql): key and eql are each [0..1]. A value is dropped when its key (the value
// itself without `key`) equals the key of one already kept — by eql(keptKey, key) when given, else as a Set compares.
function __removeDuplicates(coll, key, eql) {
  const k = __optFn(key), e = __optFn(eql);
  const arr = __asArr(coll);
  if (e === undefined) {
    const seen = new __KeyIndex();
    return arr.filter((x) => seen.addIfAbsent(k ? k(x) : x, () => true).added);
  }
  const keptKeys = [];
  return arr.filter((x) => { const kx = k ? k(x) : x; if (keptKeys.some((ky) => e(ky, kx))) return false; keptKeys.push(kx); return true; });
}
function __match(v, arms, withArg) {
  for (const arm of arms) {
    if (arm.check(v)) {
      const bound = arm.unwrap ? __asArr(v)[0] : v;
      return arm.run(bound, withArg);
    }
  }
  throw __matchFailure(v);
}
// -- match written as statements (translation.pure, matchStatements) ---------------------------------------------------
// Whether ONE value is of the type at `path`. Every object is wired to its type, which is what answers: an element (or a
// function) by its path, an instance by its class, which holds the paths of the classes it specialises (`static
// __pureIs`, translateClassDecl). A string, a number, a date has no such class: a primitive type tests the value itself.
// An object without a type is a mistake of what made it, and is an error rather than an answer.
// What `value instanceof Cls` answers for a translated class: what Pure says. An instance the class itself built
// is one at once; anything else is asked as __isA asks (an instance of a subclass, an element read from a pdb).
// The test is written by each class for itself (translateClassDecl).
function __classTest(Cls, test) {
  Object.defineProperty(Cls, Symbol.hasInstance, { value: test });
}
function __isA(v, path) {
  if (v !== null && (typeof v === "object" || typeof v === "function")) {
    if (v.__purePath !== void 0) {
      if (path === "platform::pure::metamodel::type::Any") return true;
      if (__metadataInstanceOf(v.__purePath, path)) return true;
      // A dynamically compiled element carries a __purePath the boot registry
      // does not know; fall back to the classifier it carries itself.
      const typePath = __ownTypePath(v);
      return typePath !== void 0 && __metadataSubtypeOf(typePath, path);
    }
    const is = v.constructor?.__pureIs;
    // The type of its own says more than the class (its type arguments), and is the same class but for a value classified
    // as one more specific: an enum value by its enumeration, a GenericTypeValue which is a UserDefinedGenericType.
    const typePath = is === void 0 || Object.prototype.hasOwnProperty.call(v, "classifierGenericType") ? __ownTypePath(v) : void 0;
    if (is !== void 0) {
      return is.has(path) || (typePath !== void 0 && typePath !== (is.ofClass ??= is.values().next().value) && __metadataSubtypeOf(typePath, path));
    }
    if (typePath !== void 0) return path === "platform::pure::metamodel::type::Any" || __metadataSubtypeOf(typePath, path);
  }
  const ofPrimitive = __primitiveTests.get(path);
  if (ofPrimitive !== void 0) return ofPrimitive(v);
  if (v === null || typeof v !== "object" || v instanceof Date || v instanceof Big || v instanceof Uint8Array) return false;
  throw new Error("The object {" + Object.keys(v).join(", ") + "} has no type: it cannot be matched against " + path);
}
// What a value is of a primitive type (or of Any), by the path of the type: these have no class to ask.
// Integer is a bigint, Float a number, Decimal a Big: the numeric types are DISJOINT, as in Pure (3 is an Integer, 3.0
// a Float).
const __dateButNoTime = (v) => v instanceof Date && !__isTime(v);
const __primitiveTests = new Map([
  ["platform::pure::metamodel::type::Any", (v) => v !== void 0 && v !== null],
  ...Object.entries({
    String: (v) => typeof v === "string",
    Integer: (v) => typeof v === "bigint",
    Float: (v) => typeof v === "number",
    Decimal: (v) => v instanceof Big,
    Number: (v) => typeof v === "number" || typeof v === "bigint" || v instanceof Big,
    Boolean: (v) => typeof v === "boolean",
    Date: __dateButNoTime,
    StrictDate: __dateButNoTime,
    DateTime: __dateButNoTime,
    StrictTime: (v) => __isTime(v),
    Binary: (v) => v instanceof Uint8Array,
  }).map(([name, test]) => ["platform::pure::metamodel::type::primitives::" + name, test]),
]);
// The path of the type a value carries, undefined when it carries none.
function __ownTypePath(v) {
  const type = v.classifierGenericType?.type;
  const path = type?.__purePath ?? type?.path;
  return typeof path === "string" ? path : void 0;
}
// What an arm of one value binds, when what is matched may be a collection: its value.
function __matchedOne(v) {
  return __asArr(v)[0];
}
// What a match no arm takes fails with: the value and its type (42 instanceOf Integer), between brackets when there
// is not exactly one.
function __matchFailure(v) {
  const values = __asArr(v).map((x) => __toString(x) + " instanceOf " + String(__typePath(__genericType(x)?.type) ?? "Any").split("::").pop());
  return new Error("Match failure: " + (values.length === 1 ? values[0] : "[" + values.join(", ") + "]"));
}
function __lambdaParamType(lam) {
  const path = lam && lam.__purePath;
  if (!path) return null;
  const pdo = __pureResolve(path);
  const params = __asArr(pdo.parameters);
  if (params.length === 0) return null;
  const p = params[0];
  const t = p.genericType && p.genericType.type;
  const typePath = t && (t.__purePath ?? t.path) || "platform::pure::metamodel::type::Any";
  let lower = 0;
  let upper;
  const m = p.multiplicity;
  if (m) {
    const lb = m.lowerBound;
    if (lb != null && lb.value != null) lower = lb.value;
    const ub = m.upperBound;
    if (ub != null && ub.value != null) upper = ub.value;
  }
  return { typePath, lower, upper };
}
function __matchDynamic(value, lambdas, withArg) {
  for (const lam of __asArr(lambdas)) {
    const pt = __lambdaParamType(lam);
    if (pt && __matchType(value, pt.typePath, pt.lower, pt.upper)) {
      const bound = pt.upper === 1 ? __asArr(value)[0] : value;
      return withArg !== void 0 ? lam(bound, withArg) : lam(bound);
    }
  }
  throw __matchFailure(value);
}
// Whether there are as many values as an arm takes, each of its type: `test` when the translator wrote the test of the
// type (matchArmTest), the type by its path when the arms are only known at run time (__matchDynamic).
function __each(v, lower, upper, test) {
  const isArr = Array.isArray(v);
  const size = isArr ? v.length : v === void 0 || v === null ? 0 : 1;
  if (size < lower || (upper !== void 0 && size > upper)) return false;
  return isArr ? v.every((e) => test(e)) : size === 0 || test(v);
}
function __matchType(v, typePath, lower, upper) {
  return __each(v, lower, upper, (e) => __isA(e, typePath));
}
// --- Persistent maps --------------------------------------------------------
// A Pure Map never changes: put, putAll and remove return a new map. A __PureMap shares all but one path of its
// structures with the map it came from, O(log n), where copying every entry made a map grown in a loop
// quadratic. Keys compare with ===, as before. A hash trie finds a key's entry ({key, hash, value, seq}), and a
// vector holds the entries by insertion position (null where one was removed), so the order is the insertion
// order. `__mapEntries` stays the [k, v] array every other reader uses, built on its first read. No array or
// node is written once a map holds it, so every earlier map stays valid and unchanged.

// The vector: a 32-way trie of full leaves plus a tail of up to 32 (Clojure's PersistentVector).
const __PV_EMPTY = { count: 0, shift: 5, root: [], tail: [] };
function __pvTailOffset(v) {
  return v.count < 32 ? 0 : ((v.count - 1) >>> 5) << 5;
}
function __pvNewPath(level, leaf) {
  return level === 0 ? leaf : [__pvNewPath(level - 5, leaf)];
}
function __pvPushTail(count, level, parent, leaf) {
  const sub = ((count - 1) >>> level) & 31;
  const result = parent.slice();
  result[sub] = level === 5
    ? leaf
    : parent[sub] !== void 0 ? __pvPushTail(count, level - 5, parent[sub], leaf) : __pvNewPath(level - 5, leaf);
  return result;
}
function __pvAppend(v, x) {
  if (v.count - __pvTailOffset(v) < 32) return { count: v.count + 1, shift: v.shift, root: v.root, tail: [...v.tail, x] };
  // The tail is full: it becomes a leaf, under a new root when the trie is full at this height.
  const overflow = (v.count >>> 5) > (1 << v.shift);
  return {
    count: v.count + 1,
    shift: overflow ? v.shift + 5 : v.shift,
    root: overflow ? [v.root, __pvNewPath(v.shift, v.tail)] : __pvPushTail(v.count, v.shift, v.root, v.tail),
    tail: [x],
  };
}
function __pvSet(v, i, x) {
  if (i >= __pvTailOffset(v)) {
    const tail = v.tail.slice();
    tail[i & 31] = x;
    return { count: v.count, shift: v.shift, root: v.root, tail };
  }
  const setIn = (node, level) => {
    const result = node.slice();
    const sub = (i >>> level) & 31;
    result[sub] = level === 0 ? x : setIn(node[sub], level - 5);
    return result;
  };
  return { count: v.count, shift: v.shift, root: setIn(v.root, v.shift), tail: v.tail };
}
function __pvForEach(v, f) {
  const walk = (node, level) => node.forEach((child) => (level === 0 ? f(child) : walk(child, level - 5)));
  if (__pvTailOffset(v) > 0) walk(v.root, v.shift);
  v.tail.forEach((x) => f(x));
}

// The hash trie (Bagwell's HAMT): a node is a bitmap of the occupied 5-bit hash fragments and its children in
// bit order, each an entry or a deeper node; keys with equal hashes share a collision node.
const __pmObjectHashes = new WeakMap();
let __pmNextObjectId = 1;
function __pmStringHash(s) {
  let h = 0;
  for (let i = 0; i < s.length; i++) h = (Math.imul(h, 31) + s.charCodeAt(i)) | 0;
  return h;
}
function __pmHash(k) {
  switch (typeof k) {
    case "string": return __pmStringHash(k);
    case "bigint": return Number(BigInt.asIntN(32, k));
    case "number": return Number.isInteger(k) && Math.abs(k) < 2147483648 ? k | 0 : __pmStringHash(String(k));
    case "boolean": return k ? 1231 : 1237;
    case "object":
    case "function": {
      if (k === null) return 0;
      let hash = __pmObjectHashes.get(k);
      if (hash === void 0) {
        hash = __pmValueHash(k) ?? __pmNextObjectId++;
        __pmObjectHashes.set(k, hash);
      }
      return hash;
    }
    default: return __pmStringHash(String(k));
  }
}
// The hash of an object that equals another by what it holds: a date, a decimal, an element (its path), a value of
// an enumeration (its name), a variant (its JSON), an instance of a class with <<equality.Key>> properties. Undefined for any other, which
// is a key by its identity.
function __pmValueHash(k) {
  if (k instanceof Date) return __pmStringHash(__toString(k));
  if (k instanceof Big) return __pmStringHash(k.toString());
  if (k.__variantJson !== void 0) return __pmStringHash(__variantJsonStr(k.__variantJson));
  if (typeof k.__purePath === "string") return __pmStringHash(k.__purePath);
  const cgt = k.classifierGenericType;
  if (__isEnumValue(k, cgt)) return __pmStringHash(String(k.name));
  const keys = cgt && cgt.__equalityKeys;
  if (!Array.isArray(keys) || keys.length === 0) return void 0;
  return keys.flatMap((name) => __asArr(k[name])).reduce((h, v) => (Math.imul(h, 31) + __pmHash(v)) | 0, 17);
}
function __pmSameKey(a, b) {
  return a === b
    || a !== null && b !== null && typeof a === "object" && typeof b === "object"
      && __pmValueHash(a) !== void 0 && __pmValueHash(b) !== void 0 && __eq(a, b);
}
function __pmBitCount(x) {
  const a = x - ((x >>> 1) & 0x55555555);
  const b = (a & 0x33333333) + ((a >>> 2) & 0x33333333);
  return Math.imul((b + (b >>> 4)) & 0x0f0f0f0f, 0x01010101) >>> 24;
}
function __pmBit(hash, shift) {
  return 1 << ((hash >>> shift) & 31);
}
function __pmIndex(node, bit) {
  return __pmBitCount(node.bitmap & (bit - 1));
}
function __pmHasKey(entry, key, hash) {
  return entry.hash === hash && __pmSameKey(entry.key, key);
}
function __pmFind(node, key, hash, shift) {
  if (node === null) return void 0;
  if (node.entries !== void 0) return node.hash === hash ? node.entries.find((e) => __pmSameKey(e.key, key)) : void 0;
  const bit = __pmBit(hash, shift);
  if ((node.bitmap & bit) === 0) return void 0;
  const child = node.children[__pmIndex(node, bit)];
  if (child.seq !== void 0) return __pmHasKey(child, key, hash) ? child : void 0;
  return __pmFind(child, key, hash, shift + 5);
}
function __pmTrieWith(node, shift, entry) {
  if (node === null) return { bitmap: __pmBit(entry.hash, shift), children: [entry] };
  if (node.entries !== void 0) {
    if (node.hash === entry.hash) {
      const i = node.entries.findIndex((e) => __pmSameKey(e.key, entry.key));
      return { hash: node.hash, entries: i < 0 ? [...node.entries, entry] : node.entries.map((e, j) => (j === i ? entry : e)) };
    }
    // A different hash reaching a collision node: put the node under a bitmap at this level, then add.
    return __pmTrieWith({ bitmap: __pmBit(node.hash, shift), children: [node] }, shift, entry);
  }
  const bit = __pmBit(entry.hash, shift);
  const index = __pmIndex(node, bit);
  if ((node.bitmap & bit) === 0) {
    const children = node.children.slice();
    children.splice(index, 0, entry);
    return { bitmap: node.bitmap | bit, children };
  }
  const child = node.children[index];
  const newChild = child.seq === void 0
    ? __pmTrieWith(child, shift + 5, entry)
    : __pmHasKey(child, entry.key, entry.hash) ? entry : __pmMerge(child, entry, shift + 5);
  const children = node.children.slice();
  children[index] = newChild;
  return { bitmap: node.bitmap, children };
}
// The node holding two entries of different keys from `shift` down; different hashes differ by shift 30.
function __pmMerge(a, b, shift) {
  if (a.hash === b.hash) return { hash: a.hash, entries: [a, b] };
  const fa = (a.hash >>> shift) & 31;
  const fb = (b.hash >>> shift) & 31;
  if (fa === fb) return { bitmap: 1 << fa, children: [__pmMerge(a, b, shift + 5)] };
  return { bitmap: (1 << fa) | (1 << fb), children: fa < fb ? [a, b] : [b, a] };
}
// The node without the key: the node itself when absent, null when nothing is left; a node left with one entry
// is replaced by that entry in its parent.
function __pmTrieWithout(node, shift, key, hash) {
  if (node === null) return null;
  if (node.entries !== void 0) {
    if (node.hash !== hash || !node.entries.some((e) => __pmSameKey(e.key, key))) return node;
    return { hash: node.hash, entries: node.entries.filter((e) => !__pmSameKey(e.key, key)) };
  }
  const bit = __pmBit(hash, shift);
  if ((node.bitmap & bit) === 0) return node;
  const index = __pmIndex(node, bit);
  const child = node.children[index];
  const isEntry = child.seq !== void 0;
  if (isEntry && !__pmHasKey(child, key, hash)) return node;
  const newChild = isEntry ? null : __pmSingleEntryOf(__pmTrieWithout(child, shift + 5, key, hash));
  if (newChild === child) return node;
  if (newChild !== null) {
    const children = node.children.slice();
    children[index] = newChild;
    return { bitmap: node.bitmap, children };
  }
  if (node.children.length === 1) return null;
  return { bitmap: node.bitmap ^ bit, children: node.children.filter((c, j) => j !== index) };
}
function __pmSingleEntryOf(node) {
  if (node !== null && node.children !== void 0 && node.children.length === 1 && node.children[0].seq !== void 0) return node.children[0];
  if (node !== null && node.entries !== void 0 && node.entries.length === 1) return node.entries[0];
  return node;
}

// The keys met while a collection is read, told apart as those of a map are: by value where a key equals another by
// what it holds. Local to the function reading the collection, which is why it is written in place.
class __KeyIndex {
  constructor() {
    this.entries = [];
    this.byHash = new Map();
  }
  // The entry of the key, made with `valueOf()` when the key is a new one; `added` says whether it is.
  addIfAbsent(key, valueOf) {
    const hash = __pmHash(key);
    const sameHash = this.byHash.get(hash) ?? [];
    const existing = sameHash.find((e) => __pmSameKey(e.key, key));
    if (existing !== void 0) return { added: false, value: existing.value };
    const entry = { key, value: valueOf() };
    if (sameHash.length === 0) this.byHash.set(hash, sameHash);
    sameHash.push(entry);
    this.entries.push(entry);
    return { added: true, value: entry.value };
  }
}

class __PureMap {
  constructor(index, order, size) {
    this.__index = index;
    this.__order = order;
    this.__size = size;
    this.__entries = void 0;
  }
  get __mapEntries() {
    if (this.__entries === void 0) {
      const entries = [];
      __pvForEach(this.__order, (e) => {
        if (e !== null) entries.push([e.key, e.value]);
      });
      this.__entries = Object.freeze(entries);
    }
    return this.__entries;
  }
}
const __PM_EMPTY = new __PureMap(null, __PV_EMPTY, 0);
function __pmEntry(m, key) {
  return __pmFind(m.__index, key, __pmHash(key), 0);
}
function __pmWith(m, key, value) {
  const hash = __pmHash(key);
  const existing = __pmFind(m.__index, key, hash, 0);
  if (existing === void 0) {
    const entry = { key, hash, value, seq: m.__order.count };
    return new __PureMap(__pmTrieWith(m.__index, 0, entry), __pvAppend(m.__order, entry), m.__size + 1);
  }
  if (existing.value === value) return m;
  const entry = { key: existing.key, hash, value, seq: existing.seq };
  return new __PureMap(__pmTrieWith(m.__index, 0, entry), __pvSet(m.__order, existing.seq, entry), m.__size);
}
function __pmWithout(m, key) {
  const hash = __pmHash(key);
  const existing = __pmFind(m.__index, key, hash, 0);
  if (existing === void 0) return m;
  const removed = new __PureMap(__pmTrieWithout(m.__index, 0, key, hash), __pvSet(m.__order, existing.seq, null), m.__size - 1);
  // Rebuilt without the positions removals left once they outnumber the entries.
  return removed.__order.count > 32 && removed.__size * 2 < removed.__order.count ? __pmWithEntries(__PM_EMPTY, removed.__mapEntries) : removed;
}
function __pmWithEntries(m, entries) {
  return entries.reduce((acc, [k, v]) => __pmWith(acc, k, v), m);
}
// A __PureMap with the entries of any map value: a map built as a literal { __mapEntries } is converted.
function __pmOf(m) {
  return m instanceof __PureMap ? m : __pmWithEntries(__PM_EMPTY, __mapEntriesOf(m));
}

function __isMap(m) {
  return m instanceof __PureMap || (!!m && typeof m === "object" && Array.isArray(m.__mapEntries));
}
function __mapEntriesOf(m) {
  return __isMap(m) ? m.__mapEntries : [];
}
function __newMap(pairs) {
  return pairs === void 0 ? __PM_EMPTY : __pmWithPairs(__PM_EMPTY, Array.isArray(pairs) ? pairs : [pairs]);
}
function __pmWithPairs(m, pairs) {
  return pairs.reduce((acc, p) => __pmWith(acc, p.first, p.second), m);
}
function __mapPut(m, k, v) {
  return __pmWith(__pmOf(m), k, v);
}
function __mapRemoveAll(m, keys) {
  return __asArr(keys).reduce((acc, k) => __pmWithout(acc, k), __pmOf(m));
}
// platform::pure::functions::collection::removeAll(set, other): `set` minus every
// element __eq to one in `other` (so <<equality.Key>> classes compare by key).
// A map receiver keeps map semantics.
function __removeAll(set, other) {
  if (set !== null && typeof set === "object" && !Array.isArray(set) && set.__mapEntries !== undefined) {
    return __mapRemoveAll(set, other);
  }
  const os = __asArr(other);
  return __asArr(set).filter((x) => !os.some((o) => __eq(x, o)));
}
function __mapKeyValues(m) {
  // __pair: a Pair with its classifier, so genericType()/type() answer for it as for any built Pair.
  return __mapEntriesOf(m).map(([k, v]) => __pair(k, v));
}
function __mapKeys(m) {
  return __mapEntriesOf(m).map((x) => x[0]);
}
function __mapValues(m) {
  return __mapEntriesOf(m).map((x) => x[1]);
}
function __mapGetIfAbsentPut(m, k, keyFn) {
  const got = __mapGet(m, k);
  return got.length > 0 ? got[0] : keyFn(k);
}
function __contains(coll, x) {
  if (typeof coll === "string") return coll.includes(String(x));
  return __asArr(coll).some((y) => __eq(x, y));
}
function __containsBy(coll, x, eqFn) {
  return __asArr(coll).some((y) => eqFn(x, y));
}
function __multiIf(pairs, defaultFn) {
  for (const p of __asArr(pairs)) {
    if (p.first()) return p.second();
  }
  return defaultFn();
}
function __mapPutAll(m, kvs) {
  const map = __pmOf(m);
  if (Array.isArray(kvs)) return __pmWithPairs(map, kvs);
  if (__isMap(kvs)) return map.__size === 0 ? __pmOf(kvs) : __pmWithEntries(map, kvs.__mapEntries);
  if (kvs && typeof kvs === "object" && "first" in kvs && "second" in kvs) return __pmWith(map, kvs.first, kvs.second);
  return map;
}
function __mapRemove(m, k) {
  return __pmWithout(__pmOf(m), k);
}
function __mapGet(m, k) {
  // Pure `map->get(k)` is V[0..1] -> array representation ([] or [value]).
  const entry = __pmEntry(__pmOf(m), k);
  return entry === void 0 ? [] : [entry.value];
}
function __groupBy(coll, keyFn) {
  const groups = new __KeyIndex();
  __asArr(coll).forEach((x) => groups.addIfAbsent(keyFn(x), () => []).value.push(x));
  return __pmWithEntries(__PM_EMPTY, groups.entries.map((e) => [e.key, __newOf("platform$pure$functions$collection$List", { values: e.value })]));
}
const __DATE = /^(\d{1,9})(?:-(\d{1,2})(?:-(\d{1,2})(?:T(\d{1,2})(?::(\d{1,2})(?::(\d{1,2})(?:\.\d+)?)?)?(?:[zZ]|[+-](\d{2})(\d{2}))?)?)?)?$/;
// Whether the text is a date: a year, then as many of its parts as are written, each within its range.
function __isDate(text) {
  const m = __DATE.exec(text);
  const within = (part, first, last) => part === undefined || (Number(part) >= first && Number(part) <= last);
  return m !== null && within(m[2], 1, 12) && (m[3] === undefined || within(m[3], 1, __lastDayOfMonth(BigInt(m[1]), Number(m[2]))))
    && within(m[4], 0, 23) && within(m[5], 0, 59) && within(m[6], 0, 59) && within(m[7], 0, 17) && within(m[8], 0, 59);
}
function __parseDate(s) {
  const text = String(s).trim();
  if (!__isDate(text)) throw __unreadable(text);
  return __pdate(text);
}
const __INTEGER_MIN = -(2n ** 63n);
const __INTEGER_MAX = 2n ** 63n - 1n;
function __parseInteger(s) {
  // Pure Integer = BigInt, of 64 bits as on the other hosts: a sign, digits and surrounding whitespace, within
  // the range. BigInt alone has no range, and reads '' and '0x10'.
  const text = String(s).trim();
  const value = /^[+-]?\d+$/.test(text) ? BigInt(text.replace(/^\+/, "")) : undefined;
  if (value === undefined || value < __INTEGER_MIN || value > __INTEGER_MAX) throw __unreadable(text);
  return value;
}
// inferType(cells): the type a CSV column's cells have, by the rules of inferType.pure — the
// same as bootstrap's StringNatives, Truffle's InferTypeNode and the Java platform's PureValues.
// Whether a text is a day of the calendar: 2020-02-30 is none.
function __isDay(cell) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(cell)) return false;
  const [year, month, day] = cell.split("-").map(Number);
  const leap = (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0;
  return month >= 1 && month <= 12 && day >= 1 && day <= [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31][month - 1];
}
function __inferCellKind(cell) {
  if (/^(true|false)$/i.test(cell)) return "Boolean";
  if (/^[+-]?\d+$/.test(cell)) {
    const v = BigInt(cell.replace(/^\+/, ""));
    return v >= __INTEGER_MIN && v <= __INTEGER_MAX ? "Integer" : "Float";
  }
  if (/^[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?$/.test(cell)) return "Float";
  if (/^[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?[dD]$/.test(cell)) return "Decimal";
  if (__isDay(cell)) return "StrictDate";
  if (/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:?\d{2})$/.test(cell)) return "Date";
  return "String";
}
function __inferType(cells) {
  const isNumber = (k) => k === "Integer" || k === "Float" || k === "Decimal";
  const isDate = (k) => k === "Date" || k === "StrictDate";
  const ofNumbers = (a, b) => (a === "Decimal" || b === "Decimal" ? "Decimal" : "Float");
  const kind = (cells === void 0 ? [] : Array.isArray(cells) ? cells : [cells])
    .map((raw) => (raw === null || raw === void 0 ? "" : String(raw).trim()))
    .filter((cell) => cell !== "" && cell !== "null")
    .map(__inferCellKind)
    .reduce((acc, k) => (acc === null || acc === k ? k : isNumber(acc) && isNumber(k) ? ofNumbers(acc, k) : isDate(acc) && isDate(k) ? "Date" : "String"), null);
  return __pureResolve("platform::pure::metamodel::type::primitives::" + (kind ?? "String"));
}
function __parseFloat(s) {
  const text = String(s).trim();
  if (!/^[+-]?(NaN|Infinity|(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?[fFdD]?)$/.test(text)) throw __unreadable(text);
  return parseFloat(text);
}
function __substring(s, start, end) {
  const from = Number(start), to = end === undefined ? s.length : Number(end);
  if (from < 0 || from > to || to > s.length) throw new Error("substring [" + from + ", " + to + ") out of bounds for a String of " + s.length + " character(s)");
  return s.substring(from, to);
}
function __parseDecimalScaled(s, scale) {
  return Number(parseFloat(String(s)).toFixed(Number(scale)));
}
function __fold(coll, fn, seed) {
  const arr = coll === void 0 ? [] : Array.isArray(coll) ? coll : [coll];
  let acc = seed;
  for (const item of arr) acc = fn(item, acc);
  return acc;
}
// -- updatability (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md) ----------------------------------------------------------
// A value the compiler marked updatable in place holds the only reference to its array, which may then be changed in place
// instead of copied — when it is an array this runtime may change: not frozen (a metadata read is). Anything else
// is copied, as without the mark.
function __growable(a) { return Array.isArray(a) && !Object.isFrozen(a); }
function __addInPlace(a, v) {
  if (__growable(a)) { a.push(v); return a; }
  return [...__asArr(a), v];
}
function __addAtInPlace(a, i, v) {
  const n = __num(i);
  if (__growable(a)) { a.splice(n, 0, v); return a; }
  const arr = __asArr(a);
  return [...arr.slice(0, n), v, ...arr.slice(n)];
}
function __concatInPlace(a, b) {
  if (__growable(a)) { for (const x of __asArr(b)) a.push(x); return a; }
  return __concat(a, b);
}
function __reverseInPlace(a) {
  if (__growable(a)) return a.reverse();
  return __asArr(a).slice().reverse();
}
// The same on a value updatable in place when `updatableInPlace`: updatable in place if the caller passed a parameter updatable in place.
function __addIfUpdatableInPlace(a, v, updatableInPlace) { return updatableInPlace ? __addInPlace(a, v) : [...__asArr(a), v]; }
function __addAtIfUpdatableInPlace(a, i, v, updatableInPlace) {
  if (updatableInPlace) return __addAtInPlace(a, i, v);
  const arr = __asArr(a), n = __num(i);
  return [...arr.slice(0, n), v, ...arr.slice(n)];
}
function __concatIfUpdatableInPlace(a, b, updatableInPlace) { return updatableInPlace ? __concatInPlace(a, b) : __concat(a, b); }
function __reverseIfUpdatableInPlace(a, updatableInPlace) { return updatableInPlace ? __reverseInPlace(a) : __asArr(a).slice().reverse(); }
// Bit i of an updatability mask: whether a call passed its i-th argument updatable in place. A call that passes no mask (a
// dynamic one) passes nothing updatable in place.
function __updatableInPlaceBit(mask, bit) { return ((mask | 0) & bit) !== 0; }
// fold(coll, step, init), telling each step whether it holds the only reference to its accumulator: the first when
// init was passed updatable in place, each next one when the previous step's result is updatable in place (stepResultUpdatableInPlace), or is updatable in place
// whenever its accumulator was (stepResultUpdatableInPlaceIfAccumulator).
function __foldUpdatingInPlace(coll, init, initUpdatableInPlace, stepResultUpdatableInPlace, stepResultUpdatableInPlaceIfAccumulator, step) {
  const arr = coll === void 0 ? [] : Array.isArray(coll) ? coll : [coll];
  let acc = init, updatableInPlace = initUpdatableInPlace;
  for (const item of arr) {
    acc = step(item, acc, updatableInPlace);
    updatableInPlace = stepResultUpdatableInPlace || (stepResultUpdatableInPlaceIfAccumulator && updatableInPlace);
  }
  return acc;
}
// The value of a call typed [1] to a function that computes on arrays (map, sort, reverse over one value): the value
// itself, since only a [1] is a bare value.
function __one(v) {
  return Array.isArray(v) && v.length === 1 ? v[0] : v;
}
function __asArr(v) {
  return v === void 0 || v === null ? [] : Array.isArray(v) ? v : [v];
}
// [0..1] producers (return an array: [] or [element]) per the convention that
// [0..1]/[*] are arrays and [1] is a scalar. __asArr tolerates scalar slots.
function __head(x) { return __asArr(x).slice(0, 1); }
function __last(x) { const a = __asArr(x); return a.length ? a.slice(-1) : []; }
function __find(c, pred) { for (const e of __asArr(c)) { if (pred(e)) return [e]; } return []; }
// exists/forAll over a [*] (tolerate an absent/undefined collection as []).
function __exists(c, pred) { return __asArr(c).some(pred); }
function __forAll(c, pred) { return __asArr(c).every(pred); }
function __concat(a, b) {
  return [...__asArr(a), ...__asArr(b)];
}
function __sameElements(a, b) {
  const aa = __asArr(a);
  const bb = __asArr(b);
  if (aa.length !== bb.length) return false;
  const matched = new Array(bb.length).fill(false);
  outer: for (const x of aa) {
    for (let i = 0; i < bb.length; i++) {
      if (matched[i]) continue;
      if (__eq(x, bb[i])) {
        matched[i] = true;
        continue outer;
      }
    }
    return false;
  }
  return true;
}
function __isEmpty(v) {
  return __asArr(v).length === 0;
}
function __isNotEmpty(v) {
  return __asArr(v).length > 0;
}
function __filter(coll, fn) {
  return __asArr(coll).filter(fn);
}
function __map(coll, fn) {
  // `fn` is usually a translated arrow, but Pure also maps with a function
  // VALUE — a Property (`$people->map($lastNameProperty)`) or a metadata
  // function proxy — which __eval knows how to apply.
  const f = typeof fn === "function" ? fn : (x) => __eval(fn, x);
  return __asArr(coll).flatMap((x) => __asArr(f(x)));
}
function __at(coll, i) {
  const arr = __asArr(coll);
  const idx = Number(i);
  if (idx < 0 || idx >= arr.length) {
    throw new Error("The system is trying to get an element at offset " + idx + " where the collection is of size " + arr.length);
  }
  return arr[idx];
}
function __size(coll) {
  return BigInt(__asArr(coll).length);
}
function __take(coll, n) {
  const N = Number(n);
  return N <= 0 ? [] : __asArr(coll).slice(0, N);
}
function __drop(coll, n) {
  const N = Number(n);
  return __asArr(coll).slice(N < 0 ? 0 : N);
}
function __range(a, b, step) {
  const start = b === void 0 ? 0n : BigInt(a);
  const end = b === void 0 ? BigInt(a) : BigInt(b);
  const s = step === void 0 ? 1n : BigInt(step);
  // Contract message — pinned by tests::range::testRangeStepError.
  if (s === 0n) throw new Error("range step must not be 0");
  if (s === 1n) {
    if (start >= end) return [];
    const n = Number(end - start);
    const out = new Array(n);
    for (let i = 0; i < n; i++) out[i] = start + BigInt(i);
    return out;
  }
  // Stepped (possibly negative): stop before `end` in the direction of travel.
  const out = [];
  if (s > 0n) for (let i = start; i < end; i += s) out.push(i);
  else for (let i = start; i > end; i += s) out.push(i);
  return out;
}
const POINTER_PREFIX = "platform::pure::metamodel::pointer::";
function __pgr_pointerPath(v) {
  if (!v || typeof v !== "object") return null;
  const cgt = v.classifierGenericType;
  if (!cgt || typeof cgt !== "object" || !cgt.type || typeof cgt.type !== "object") return null;
  const typePath = cgt.type.path;
  if (typeof typePath !== "string" || !typePath.startsWith(POINTER_PREFIX)) return null;
  // Property/QualifiedProperty pointers carry an `element` (the property name);
  // their `path` is the OWNER, not a target element — don't resolve them (they
  // stay as pointers, like on the JVM). Only element-level pointers (path IS the
  // full element path) get resolved.
  if (v.element !== void 0) return null;
  return typeof v.path === "string" ? v.path : null;
}
function __pgr_resolveTarget(path, byPath, resolver) {
  // Empty path is the root package: leave the pointer as-is (there is no element
  // to inline; __pureResolve always returns a truthy proxy, so we must special-
  // case before resolving or we'd read properties off a non-existent element).
  if (path === "") return void 0;
  if (path in byPath) return byPath[path];
  // __pureResolve hands back a lazy proxy whatever the path (it fails only when read), so ask the host
  // whether the element exists.
  const host = globalThis.__pureHost;
  if (host && typeof host.metadataPathToElement === "function" && host.metadataPathToElement(path, "::") === null) {
    throw new Error(__pgr_unresolvable(path));
  }
  const live = resolver(path);
  if (live !== void 0 && live !== null) return live;
  throw new Error(__pgr_unresolvable(path));
}
// The graph handed back holds no pointers: one that names nothing is an error (same message on every host).
function __pgr_unresolvable(path) {
  return "resolveAndReturnGraph: cannot resolve the pointer to '" + path + "'";
}
function __pgr_process(v, byPath, copies) {
  if (v === null || v === void 0) return v;
  if (typeof v !== "object") return v;
  if (typeof v === "bigint") return v;
  if (v instanceof Big) return v;
  if (v instanceof Date) return v;
  if (Array.isArray(v.__mapEntries)) {
    const out = [];
    for (const [k, val] of v.__mapEntries) out.push([__pgr_process(k, byPath, copies), __pgr_process(val, byPath, copies)]);
    return __pmWithEntries(__PM_EMPTY, out);
  }
  if (Array.isArray(v)) return v.map((e) => __pgr_process(e, byPath, copies));
  const ptr = __pgr_pointerPath(v);
  if (ptr !== null) {
    const target = __pgr_resolveTarget(ptr, byPath, __pureResolve);
    if (target == null) return v; // the root package
    return __pgr_process(target, byPath, copies);
  }
  if (typeof v.__purePath === "string") return v;
  const seen = copies.get(v);
  if (seen !== void 0) return seen;
  // KEEP THE CLASS, exactly as __spreadEager does for `^$x(...)`. This walk rebuilds every object in
  // the graph, so cloning into a bare `{}` meant every element `compile()` returned was a plain
  // Object: the `new X(...)` instances the translator emits were silently demoted to untyped bags on
  // the way out, and none of the generated `_<property>()` accessors were reachable on a compiled
  // graph. The clone is still created BEFORE the recursion, so the cycle guard below is unaffected.
  const proto = Object.getPrototypeOf(v);
  const clone = proto === null || proto === Object.prototype ? {} : Object.create(proto);
  copies.set(v, clone);
  for (const k of Object.keys(__whole(v))) {
    if (k.startsWith("__")) {
      clone[k] = v[k];
      continue;
    }
    clone[k] = __pgr_process(v[k], byPath, copies);
  }
  return clone;
}
function __rawType(gt) {
  if (!gt || typeof gt !== "object") return void 0;
  return gt.type !== void 0 ? gt.type : void 0;
}
function __resolveAndReturnGraph(m) {
  const entries = __mapEntriesOf(m);
  if (entries.length === 0) return [];
  const byPath = {};
  for (const [k, v] of entries) byPath[k] = v;
  const copies = /* @__PURE__ */ new WeakMap();
  const out = new Array(entries.length);
  for (let i = 0; i < entries.length; i++) out[i] = __pgr_process(entries[i][1], byPath, copies);
  return out;
}
function __pureTypeNameOf(v) {
  if (typeof v === "bigint") return "Integer";
  if (v instanceof Big) return "Decimal";
  if (typeof v === "number") return "Float";
  if (typeof v === "string") return "String";
  if (typeof v === "boolean") return "Boolean";
  if (v instanceof Date) return __isTime(v) ? "StrictTime" : "Date";
  return "";
}
function __defaultCompare(a, b) {
  if ((typeof a === "number" || typeof a === "bigint") && (typeof b === "number" || typeof b === "bigint")) return a < b ? -1 : a > b ? 1 : 0;
  // A Decimal is a number as another is, and its text does not order it.
  if ((a instanceof Big || b instanceof Big) && [a, b].every((x) => typeof x === "number" || typeof x === "bigint" || x instanceof Big)) return __compareNumber(a, b);
  // Mixed primitive types order by TYPE NAME first (Pure's compare semantics:
  // a sorted [1, 2, '1'] keeps Integers before Strings — 'Integer' < 'String'),
  // except numerics, which compare numerically above regardless of subtype.
  const ta = __pureTypeNameOf(a), tb = __pureTypeNameOf(b);
  if (ta !== tb && ta !== "" && tb !== "") return ta < tb ? -1 : 1;
  const sa = __toString(a), sb = __toString(b);
  return sa < sb ? -1 : sa > sb ? 1 : 0;
}
// A [0..1] function argument: the function, or undefined for none (undefined, null, or an empty array — how an empty
// [0..1] value arrives).
function __optFn(v) {
  if (__isEmpty(v)) return undefined;
  return Array.isArray(v) ? v[0] : v;
}
// The native sort(coll, key, comp): key and comp are each [0..1].
function __sort(coll, key, comp) {
  const k = __optFn(key) || ((x) => x);
  const c = __optFn(comp) || __defaultCompare;
  // Pure comparators return an Integer (bigint); Array.sort requires a number.
  // Number() preserves the sign (all sort needs).
  return __asArr(coll).slice().sort((a, b) => Number(c(k(a), k(b))));
}
function __orElse(v, def) {
  // `orElse` RETURNS T[1], so the result has to be in the one-value representation (a bare
  // value), not the [0..1] array representation `v` arrives in. Handing `[x]` back makes the
  // value compare unequal under the `===` fast paths of a map's keys, so
  // `map->get($pdo.prop)` missed every entry when `prop` had been filled by an orElse, even
  // though Pure sees a plain String on both sides.
  if (__isEmpty(v)) return def;
  return Array.isArray(v) && v.length === 1 ? v[0] : v;
}
function __toOne(v, message) {
  const arr = __asArr(v);
  // Message pinned by Truffle's ToOneNode and bootstrap's CollectionNatives;
  // toOne(values, message) substitutes the caller's message.
  if (arr.length !== 1) {
    throw new Error(message !== undefined ? String(message) : "toOne expected exactly 1 element, got " + arr.length);
  }
  return arr[0];
}
// toOneMany(values[, message]): the values, or an error when there are none — the message, else as Truffle's
// ToOneManyNode and bootstrap's CollectionNatives word it.
function __toOneMany(v, message) {
  const arr = __asArr(v);
  if (arr.length === 0) {
    throw new Error(message !== undefined ? String(message) : "toOneMany expected at least 1 element, got 0");
  }
  return v;
}
function __isColumn(fn) {
  const cls = fn?.classifierGenericType?.type;
  return (cls?.__purePath ?? cls?.path) === "platform::pure::metamodel::relation::Column";
}
function __eval(fn, ...args) {
  if (typeof fn === "function") return fn(...args);
  if (fn && typeof fn === "object") {
    if (typeof fn.eval === "function") return fn.eval(...args);
    // A metadata-marshaled Property applied as a function (`prop->eval(inst)`)
    // is a slot read off the receiver — mirrors the interpreter's property
    // application. (QualifiedProperties with bodies dispatch through the
    // class registry's translated closures instead.)
    const cls = fn.classifierGenericType && fn.classifierGenericType.type;
    const clsPath = cls && (cls.__purePath !== void 0 ? cls.__purePath : cls.path);
    if (typeof fn.name === "string" && typeof clsPath === "string" && clsPath.endsWith("::property::Property")) {
      return __held(__pdo(args[0])[fn.name]);
    }
    // A qualified property is computed: the translated body of the receiver's class.
    if (typeof clsPath === "string" && clsPath.endsWith("::property::QualifiedProperty")) {
      return __qp(undefined, fn.id ?? fn.name, ...args);
    }
    // A column is a function from a row to its cell, read as $row.name reads it.
    if (__isColumn(fn)) {
      return __metadataInvoke("platform::pure::functions::relation::columnValue_Any_1__String_1__Any_$0_1$_", [args[0], fn.name]);
    }
    if (typeof fn.__purePath === "string") {
      return __rewrapStubs(__metadataInvoke(fn.__purePath, args));
    }
    // A function definition built at run time from an AST (`^LambdaFunction(
    // expressionSequence = ...)`) has no translated body to call. Running it
    // means translating it now — a HOST capability (it needs the translator),
    // so runtime-lib only routes; hosts without one fall through to the throw.
    if (fn.expressionSequence !== undefined && typeof globalThis.__pureHost?.hostEvaluateFunctionDefinition === "function") {
      return globalThis.__pureHost?.hostEvaluateFunctionDefinition(fn, args);
    }
  }
  throw new TypeError("__eval: not callable: " + (fn === null ? "null" : typeof fn));
}
function __evaluate(lambda, paramsList) {
  const params = __asArr(paramsList).map((p) => {
    // a List of nothing has no `values` at all
    const vs = p && (p.values !== void 0 || __instanceOf(p, { path: "platform::pure::functions::collection::List" })) ? __asArr(p.values) : [p];
    return vs.length === 1 ? vs[0] : vs;
  });
  const taken = __parameterCount(lambda, params.length);
  if (taken !== params.length) throw new Error("The function takes " + taken + " argument(s), got " + params.length);
  params.forEach((param, i) => { if (Array.isArray(param)) __checkArgument(lambda, i, param.length); });
  return __eval(lambda, ...params);
}
function __notImplemented(why) {
  throw new Error(why);
}
// One argument given none or several values: as many as its parameter may take. (One value fits every parameter in use.)
function __checkArgument(fn, i, count) {
  const parameter = __asArr(__pdo(fn)?.parameters)[i];
  const { lower, upper } = __boundsOf(parameter?.multiplicity);
  if (upper !== void 0 && count > upper) throw new Error("Argument multiplicity [" + count + "] exceeds parameter '" + parameter.name + "' declared upper bound " + upper);
  if (count < lower) throw new Error("Argument multiplicity [" + count + "] below parameter '" + parameter.name + "' declared lower bound " + lower);
}
// The bounds of a multiplicity, none for a parameter.
function __boundsOf(multiplicity) {
  const bound = (b) => { const v = __asArr(b)[0]?.value; return v === void 0 ? void 0 : Number(v); };
  return { lower: bound(multiplicity?.lowerBound) ?? 0, upper: bound(multiplicity?.upperBound) };
}
// How many arguments `fn` takes: its metadata is read only when its JavaScript function does not tell (`given` when nothing does).
function __parameterCount(fn, given) {
  const code = typeof fn === "function" ? fn : fn && typeof fn.eval === "function" ? fn.eval : undefined;
  if (code !== undefined && (code.length > 0 || given === 0)) return code.length;
  // a function without parameters has a body and no `parameters` at all
  const pdo = __pdo(fn);
  // a column takes the row it is read in, and has no `parameters` either
  if (__isColumn(pdo)) return 1;
  return pdo?.parameters || pdo?.expressionSequence ? __asArr(pdo.parameters).length : given;
}
function __durationName(units) {
  if (units && typeof units === "object" && typeof units.name === "string") return units.name;
  const s = String(units);
  return s.split(".").pop() || s;
}
const __GRAN_ORDER = ["Y", "YM", "YMD", "YMDH", "YMDHM", "YMDHMS"];
function __unitMin(unit) {
  switch (unit) {
    case "YEARS":
      return { gran: "Y", fracDigits: 0 };
    case "MONTHS":
      return { gran: "YMD", fracDigits: 0 };
    case "WEEKS":
      return { gran: "YMD", fracDigits: 0 };
    case "DAYS":
      return { gran: "YMD", fracDigits: 0 };
    case "HOURS":
      return { gran: "YMDH", fracDigits: 0 };
    case "MINUTES":
      return { gran: "YMDHM", fracDigits: 0 };
    case "SECONDS":
      return { gran: "YMDHMS", fracDigits: 0 };
    case "MILLISECONDS":
      return { gran: "YMDHMS", fracDigits: 3 };
    case "MICROSECONDS":
      return { gran: "YMDHMS", fracDigits: 6 };
    case "NANOSECONDS":
      return { gran: "YMDHMS", fracDigits: 9 };
  }
  return { gran: "Y", fracDigits: 0 };
}
function __maxGranularity(a, b) {
  return __GRAN_ORDER.indexOf(a) >= __GRAN_ORDER.indexOf(b) ? a : b;
}
function __parseLitToFields(lit) {
  const m = /^([+-]?\d+)(?:-(\d{1,2}))?(?:-(\d{1,2}))?(?:T(\d{1,2})(?::(\d{1,2})(?::(\d{1,2})(?:\.(\d+))?)?)?)?([zZ]|[+-]\d{2}:?\d{2})?$/.exec(lit);
  if (m === null) {
    return { Y: 0n, Mo: 1, Da: 1, H: 0, Mi: 0, S: 0, frac: 0n, fracDigits: 0, gran: "Y" };
  }
  const Y = BigInt(m[1]);
  const Mo = m[2] !== void 0 ? parseInt(m[2], 10) : 1;
  const Da = m[3] !== void 0 ? parseInt(m[3], 10) : 1;
  const H = m[4] !== void 0 ? parseInt(m[4], 10) : 0;
  const Mi = m[5] !== void 0 ? parseInt(m[5], 10) : 0;
  const S = m[6] !== void 0 ? parseInt(m[6], 10) : 0;
  const fracStr = m[7] || "";
  const fracDigits = fracStr.length;
  const frac = fracDigits === 0 ? 0n : BigInt(fracStr);
  let gran;
  if (m[4] === void 0) {
    gran = m[3] === void 0 ? m[2] === void 0 ? "Y" : "YM" : "YMD";
  } else if (m[5] === void 0) {
    gran = "YMDH";
  } else if (m[6] === void 0) {
    gran = "YMDHM";
  } else {
    gran = "YMDHMS";
  }
  return { Y, Mo, Da, H, Mi, S, frac, fracDigits, gran };
}
function __daysFromCivil(y, m, d) {
  const yy = m <= 2 ? y - 1n : y;
  const era = (yy >= 0n ? yy : yy - 399n) / 400n;
  const yoe = yy - era * 400n;
  const mAdj = m > 2 ? m - 3 : m + 9;
  const doy = BigInt(Math.floor((153 * mAdj + 2) / 5) + d - 1);
  const doe = yoe * 365n + yoe / 4n - yoe / 100n + doy;
  return era * 146097n + doe - 719468n;
}
function __civilFromDays(zArg) {
  const z = zArg + 719468n;
  const era = (z >= 0n ? z : z - 146096n) / 146097n;
  const doe = z - era * 146097n;
  const yoe = (doe - doe / 1460n + doe / 36524n - doe / 146096n) / 365n;
  const y = yoe + era * 400n;
  const doy = doe - (365n * yoe + yoe / 4n - yoe / 100n);
  const mp = (5n * doy + 2n) / 153n;
  const d = Number(doy - (153n * mp + 2n) / 5n) + 1;
  const m = Number(mp < 10n ? mp + 3n : mp - 9n);
  return { Y: y + (m <= 2 ? 1n : 0n), Mo: m, Da: d };
}
function __isLeapYear(Y) {
  return Y % 4n === 0n && Y % 100n !== 0n || Y % 400n === 0n;
}
function __lastDayOfMonth(Y, Mo) {
  if (Mo === 4 || Mo === 6 || Mo === 9 || Mo === 11) return 30;
  if (Mo !== 2) return 31;
  return __isLeapYear(Y) ? 29 : 28;
}
function __padYear(Y) {
  return Y >= 0n ? Y.toString().padStart(4, "0") : "-" + (-Y).toString().padStart(4, "0");
}
function __renderLit(f, gran) {
  const p2 = (n) => String(n).padStart(2, "0");
  const Y = __padYear(f.Y);
  if (gran === "Y") return Y;
  const Mo = p2(f.Mo);
  if (gran === "YM") return Y + "-" + Mo;
  const Da = p2(f.Da);
  if (gran === "YMD") return Y + "-" + Mo + "-" + Da;
  const H = p2(f.H);
  if (gran === "YMDH") return Y + "-" + Mo + "-" + Da + "T" + H;
  const Mi = p2(f.Mi);
  if (gran === "YMDHM") return Y + "-" + Mo + "-" + Da + "T" + H + ":" + Mi;
  const S = p2(f.S);
  const base = Y + "-" + Mo + "-" + Da + "T" + H + ":" + Mi + ":" + S;
  if (f.fracDigits === 0) return base;
  return base + "." + f.frac.toString().padStart(f.fracDigits, "0");
}
function __dateToFields(d) {
  const ms = d.getUTCMilliseconds();
  return {
    Y: BigInt(d.getUTCFullYear()),
    Mo: d.getUTCMonth() + 1,
    Da: d.getUTCDate(),
    H: d.getUTCHours(),
    Mi: d.getUTCMinutes(),
    S: d.getUTCSeconds(),
    frac: BigInt(ms),
    fracDigits: ms === 0 ? 0 : 3,
    gran: "YMDHMS"
  };
}
function __addMonthsFields(f, N) {
  const totalMonths = f.Y * 12n + BigInt(f.Mo - 1) + N;
  let newY, newMo;
  if (totalMonths >= 0n) {
    newY = totalMonths / 12n;
    newMo = totalMonths % 12n;
  } else {
    const q = (-totalMonths + 11n) / 12n;
    newY = -q;
    newMo = totalMonths - newY * 12n;
  }
  f.Y = newY;
  f.Mo = Number(newMo) + 1;
  const last = __lastDayOfMonth(f.Y, f.Mo);
  if (f.Da > last) f.Da = last;
}
function __addDaysFields(f, deltaDays) {
  const jd = __daysFromCivil(f.Y, f.Mo, f.Da) + deltaDays;
  const ymd = __civilFromDays(jd);
  f.Y = ymd.Y;
  f.Mo = ymd.Mo;
  f.Da = ymd.Da;
}
function __addTimeFields(f, deltaValue, deltaUnitDigits) {
  const N = f.fracDigits;
  const scaledDelta = N >= deltaUnitDigits ? deltaValue * 10n ** BigInt(N - deltaUnitDigits) : deltaValue / 10n ** BigInt(deltaUnitDigits - N);
  const scale = N === 0 ? 1n : 10n ** BigInt(N);
  const ticksPerMinute = 60n * scale;
  const ticksPerHour = 3600n * scale;
  const ticksPerDay = 86400n * scale;
  let total = BigInt(f.H) * ticksPerHour + BigInt(f.Mi) * ticksPerMinute + BigInt(f.S) * scale + f.frac + scaledDelta;
  let dayDelta;
  if (total >= 0n) {
    dayDelta = total / ticksPerDay;
    total = total % ticksPerDay;
  } else {
    const q = (-total + ticksPerDay - 1n) / ticksPerDay;
    dayDelta = -q;
    total = total - dayDelta * ticksPerDay;
  }
  if (dayDelta !== 0n) __addDaysFields(f, dayDelta);
  f.H = Number(total / ticksPerHour);
  total = total % ticksPerHour;
  f.Mi = Number(total / ticksPerMinute);
  total = total % ticksPerMinute;
  f.S = Number(total / scale);
  f.frac = total % scale;
}
function __upgradeFrac(f, target) {
  if (target <= f.fracDigits) return;
  f.frac = f.frac * 10n ** BigInt(target - f.fracDigits);
  f.fracDigits = target;
}
function __adjust(d, n, units) {
  const u = __durationName(units);
  const srcLit = d.__lit;
  const f = typeof srcLit === "string" ? __parseLitToFields(srcLit) : __dateToFields(d);
  const N = typeof n === "bigint" ? n : BigInt(n);
  const text = typeof srcLit === "string" ? srcLit : __toString(d);
  if (__GRAN_ORDER.indexOf(f.gran) < __GRAN_ORDER.indexOf("YMDH") && !["YEARS", "MONTHS", "WEEKS", "DAYS"].includes(u)) {
    throw new Error("Cannot adjust " + text + " by " + u + ": it has no time");
  }
  const min = __unitMin(u);
  if (min.fracDigits > 0) __upgradeFrac(f, min.fracDigits);
  switch (u) {
    case "YEARS":
      __addMonthsFields(f, 12n * N);
      break;
    case "MONTHS":
      __addMonthsFields(f, N);
      break;
    case "WEEKS":
      __addDaysFields(f, 7n * N);
      break;
    case "DAYS":
      __addDaysFields(f, N);
      break;
    case "HOURS":
      __addTimeFields(f, N * 3600n, 0);
      break;
    case "MINUTES":
      __addTimeFields(f, N * 60n, 0);
      break;
    case "SECONDS":
      __addTimeFields(f, N, 0);
      break;
    case "MILLISECONDS":
      __addTimeFields(f, N, 3);
      break;
    case "MICROSECONDS":
      __addTimeFields(f, N, 6);
      break;
    case "NANOSECONDS":
      __addTimeFields(f, N, 9);
      break;
  }
  if (f.Y > 999999999n || f.Y < -999999999n) {
    throw new Error("Cannot adjust " + text + " by " + N + " " + u + ": the year is out of range");
  }
  f.gran = __maxGranularity(f.gran, min.gran);
  // A real Date whenever the result fits JS Date's range, so getters and date
  // arithmetic (dateDiff) read its value. __pdate keeps the literal (__lit /
  // __fmt) and falls back to an invalid-Date carrier only for years beyond
  // ±275760, which only the literal can represent.
  return __pdate(__renderLit(f, f.gran));
}
function __dateDiff(a, b, units) {
  const ms = b.getTime() - a.getTime();
  const u = __durationName(units);
  let n = 0;
  switch (u) {
    case "DAYS":
      n = Math.floor(ms / 864e5);
      break;
    case "HOURS":
      n = Math.floor(ms / 36e5);
      break;
    case "MINUTES":
      n = Math.floor(ms / 6e4);
      break;
    case "SECONDS":
      n = Math.floor(ms / 1e3);
      break;
    case "MILLISECONDS":
      n = Math.floor(ms);
      break;
    // Pure WEEKS counts week boundaries (Sundays) crossed in the direction
    // of travel: forward counts Sundays in (a, b]; backward counts Sundays
    // in [b, a). That yields the asymmetric behaviour the tests pin:
    // Sat→Sun = +1 (forward crosses a Sun), Sun→Sat = 0 (backward starts ON
    // a Sun which doesn't count), Sun→Sun-7d = -1 (backward reaches a Sun).
    case "WEEKS":
      n = __dateDiffWeeks(a, b);
      break;
    case "MONTHS":
      n = (b.getUTCFullYear() - a.getUTCFullYear()) * 12 + (b.getUTCMonth() - a.getUTCMonth());
      break;
    case "YEARS":
      n = b.getUTCFullYear() - a.getUTCFullYear();
      break;
  }
  return BigInt(n);
}
function __dateDiffWeeks(a, b) {
  const dayA = Math.floor(a.getTime() / 864e5);
  const dayB = Math.floor(b.getTime() / 864e5);
  const sunIdx = (day) => Math.floor((day + 4) / 7);
  return dayB >= dayA ? sunIdx(dayB) - sunIdx(dayA) : sunIdx(dayB - 1) - sunIdx(dayA - 1);
}
function __datePart(d) {
  const out = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
  const Y = String(out.getUTCFullYear()).padStart(4, "0");
  const Mo = String(out.getUTCMonth() + 1).padStart(2, "0");
  const Da = String(out.getUTCDate()).padStart(2, "0");
  out.__lit = Y + "-" + Mo + "-" + Da;
  out.__fmt = Y + "-" + Mo + "-" + Da;
  return out;
}
function __year(d) {
  return BigInt(d.getUTCFullYear());
}
function __monthNumber(d) {
  return BigInt(d.getUTCMonth() + 1);
}
function __dayOfMonth(d) {
  return BigInt(d.getUTCDate());
}
function __hour(d) {
  return BigInt(d.getUTCHours());
}
function __minute(d) {
  return BigInt(d.getUTCMinutes());
}
function __second(d) {
  return BigInt(d.getUTCSeconds());
}
function __millis(d) {
  return BigInt(d.getUTCMilliseconds());
}
function __replace(s, from, to) {
  // Nothing is found before each character, and at the end
  return from === "" ? String(s).replaceAll("", () => to) : String(s).split(from).join(to);
}
// The regular expression `pat`, compiled as `source` when the two differ.
function __regexp(source, flags, pat = source) {
  try {
    return new RegExp(source, flags);
  } catch (e) {
    throw new Error('"' + pat + '" is not a regular expression');
  }
}
function __matches(s, pat) {
  return __regexp("^(?:" + pat + ")$", "", pat).test(String(s));
}
function __regexpFlags(global, params) {
  let f = global ? "g" : "";
  for (const p of __asArr(params)) {
    const nm = p && typeof p === "object" && p.name !== void 0 ? p.name : p;
    const last = String(nm).split(".").pop();
    if (last === "CASE_INSENSITIVE") f += "i";
    else if (last === "MULTILINE") f += "m";
    else if (last === "NON_NEWLINE_SENSITIVE") f += "s";
  }
  return f;
}
function __regexpReplace(s, pat, repl, replaceAll, params) {
  return String(s).replace(__regexp(pat, __regexpFlags(replaceAll === true, params)), repl);
}
function __regexpExtract(s, pat, extractAll, groupNumber, params) {
  const g = Number(groupNumber) || 0;
  const flags = __regexpFlags(false, params);
  if (extractAll === true) {
    const re = __regexp(pat, flags + "g");
    const out = [];
    let m2;
    while ((m2 = re.exec(String(s))) !== null) {
      out.push(m2[g]);
      if (m2.index === re.lastIndex) re.lastIndex++;
    }
    return out;
  }
  const m = String(s).match(__regexp(pat, flags));
  return m ? m[g] : "";
}
function __regexpIndexOf(s, pat, groupNumber, params) {
  const g = Number(groupNumber) || 0;
  const m = __regexp(pat, __regexpFlags(false, params) + "d").exec(String(s));
  if (m === null) return -1n;
  if (g === 0) return BigInt(m.index);
  const idx = m.indices;
  return idx && idx[g] ? BigInt(idx[g][0]) : -1n;
}
function __regexpCount(s, pat, params) {
  const m = String(s).match(__regexp(pat, __regexpFlags(true, params)));
  return BigInt(m ? m.length : 0);
}
function __reverseString(s) {
  return [...String(s)].reverse().join("");
}
function __joinStrings(coll, prefixOrSep, sepOrUndef, suffixOrUndef) {
  const arr = __asArr(coll).map(__toString);
  if (prefixOrSep === void 0) return arr.join("");
  if (sepOrUndef === void 0) return arr.join(String(prefixOrSep));
  if (suffixOrUndef === void 0) return arr.join(String(prefixOrSep)) + String(sepOrUndef);
  return String(prefixOrSep) + arr.join(String(sepOrUndef)) + String(suffixOrUndef);
}
function __parseBoolean(s) {
  return String(s).toLowerCase() === "true";
}
function __fail(msg) {
  throw new Error(String(msg));
}
const __metaHierarchy = {
  "platform::pure::metamodel::type::Any": [],
  "platform::pure::metamodel::type::Type": ["platform::pure::metamodel::PackageableElement", "platform::pure::metamodel::type::Any"],
  "platform::pure::metamodel::type::DataType": ["platform::pure::metamodel::type::Type", "platform::pure::metamodel::PackageableElement", "platform::pure::metamodel::type::Any"],
  "platform::pure::metamodel::type::PrimitiveType": ["platform::pure::metamodel::type::DataType", "platform::pure::metamodel::type::Type", "platform::pure::metamodel::PackageableElement", "platform::pure::metamodel::type::Any"],
  "platform::pure::metamodel::type::Class": ["platform::pure::metamodel::type::Type", "platform::pure::metamodel::PackageableElement", "platform::pure::metamodel::type::Any"],
  "platform::pure::metamodel::type::Enumeration": ["platform::pure::metamodel::type::DataType", "platform::pure::metamodel::type::Type", "platform::pure::metamodel::PackageableElement", "platform::pure::metamodel::type::Any"],
  "platform::pure::metamodel::PackageableElement": ["platform::pure::metamodel::type::Any"]
};
function __instanceOf(v, t) {
  const tPath = t && typeof t === "object" && t.path || void 0;
  if (tPath === "platform::pure::metamodel::type::Any") return v !== void 0 && v !== null;
  if (v === void 0 || v === null) return false;
  // Translated closures carry their Pure address too (`__lambda(arrow, path)`,
  // e.g. a captured lambda value); their classifier comes from that address.
  if ((typeof v === "object" || typeof v === "function") && v.__purePath && tPath) {
    // Registry miss falls through to the value's own classifier — dynamically
    // compiled elements carry a __purePath the boot-immutable registry
    // doesn't know; they are self-describing (see __matchType).
    if (__metadataInstanceOf(v.__purePath, tPath)) return true;
    const cgt = v.classifierGenericType && v.classifierGenericType.type;
    const cgtPath = cgt && (cgt.__purePath !== void 0 ? cgt.__purePath : cgt.path);
    if (typeof cgtPath === "string") return __metadataSubtypeOf(cgtPath, tPath);
    return false;
  }
  if (__isTime(v)) return tPath === "platform::pure::metamodel::type::primitives::StrictTime";
  if (v instanceof Date) {
    return tPath === "platform::pure::metamodel::type::primitives::Date" || tPath === "platform::pure::metamodel::type::primitives::StrictDate" || tPath === "platform::pure::metamodel::type::primitives::DateTime";
  }
  if (typeof v === "string") {
    return tPath === "platform::pure::metamodel::type::primitives::String";
  }
  if (typeof v === "bigint") {
    return tPath === "platform::pure::metamodel::type::primitives::Integer" || tPath === "platform::pure::metamodel::type::primitives::Number";
  }
  if (v instanceof Big) {
    return tPath === "platform::pure::metamodel::type::primitives::Decimal" || tPath === "platform::pure::metamodel::type::primitives::Number";
  }
  if (typeof v === "number") {
    return tPath === "platform::pure::metamodel::type::primitives::Float" || tPath === "platform::pure::metamodel::type::primitives::Number";
  }
  if (typeof v === "boolean") {
    return tPath === "platform::pure::metamodel::type::primitives::Boolean";
  }
  // Two vestigial tag branches used to sit here, `v._kind` (a type-leaf name concatenated into a
  // path) and `v._type` (a flattened supertype chain). Both said what the NEXT branch derives
  // properly from `classifierGenericType` by walking generalizations, and both were dead: nothing
  // in the repo produced `_kind`, and `_type`'s producer (instanceTypeEntry) had no callers.
  //
  // They were also a hazard, because one underscore is the namespace of the generated property
  // accessors (`_<name>()`). `_kind` tested for TRUTHINESS, so once ReadPointerRef — which has a
  // `kind` property — carried a `_kind` METHOD, the dead branch fired on a function, built a
  // garbage path and made `instanceOf(ReadPointerRef)` answer false. Every one of the 149 pdb
  // goldens differed as a result.
  if (typeof v === "object" && v.classifierGenericType && v.classifierGenericType.type && tPath) {
    return __subtypeViaGeneralizations(v.classifierGenericType.type, tPath);
  }
  return false;
}
function __subtypeViaGeneralizations(cls, tPath) {
  if (cls === void 0 || cls === null) return false;
  if (typeof cls.path === "string") {
    return cls.path === tPath || __metadataSubtypeOf(cls.path, tPath);
  }
  for (const g of __asArr(cls.generalizations)) {
    const gt = g && g.general && g.general.type;
    if (gt && __subtypeViaGeneralizations(gt, tPath)) return true;
  }
  return false;
}
function __validateCgt(userCgt, holderTypePath) {
  if (userCgt === null || typeof userCgt !== "object") return userCgt;
  const t = userCgt.type;
  if (t === null || typeof t !== "object") return userCgt;
  const tp = typeof t.path === "string" ? t.path : typeof t.__purePath === "string" ? t.__purePath : "";
  // (1) Same raw type \u2014 the common case.
  if (tp === holderTypePath) return userCgt;
  // (2) Proposed type is a compile-pure pointer (TempCompilerPointer) whose target
  // is being built right now \u2014 e.g. buildEnumerationSkeleton wires an enum value's
  // classifier as a pointer to the enum it's about to register. A pointer is
  // compile-internal, not a user raw-type swap; accept (mirrors the JVM's
  // validateClassifierOverride). Must run before the generalization walk: pointers
  // carry only `path`, so resolving their generalizations would be wrong.
  const tcgt = t.classifierGenericType;
  if (tcgt && typeof tcgt === "object" && tcgt.type && typeof tcgt.type.path === "string"
      && tcgt.type.path.startsWith(POINTER_PREFIX)) return userCgt;
  // (3) Proposed is a subtype of the expected metaclass \u2014 the enum-value pattern
  // re-classifying ^Enum(...) as a specific user enumeration.
  if (__subtypeViaGeneralizations(t, holderTypePath)) return userCgt;
  throw new Error("Cannot change classifierGenericType.type from '" + holderTypePath + "' to '" + tp + "'. The classifier's raw type is system-managed (derived from the instance's metaclass) \u2014 only typeArguments, multiplicityArguments and typeVariableValues are user-customizable. Use platform::pure::functions::lang::new(GenericType[1]) to construct an instance with a different metaclass.");
}
// An instance is made from a type with an argument for each of its class's parameters.
function __requireArguments(path, kind, parameters, args) {
  const names = __asArr(parameters).map((p) => p.name);
  const given = __asArr(args).length;
  if (names.length !== given) {
    throw new Error("The class '" + path + "' expects " + names.length + " " + kind + " argument" + (names.length === 1 ? "" : "s")
      + (names.length === 0 ? "" : " (" + names.join(", ") + ")") + ", got " + given);
  }
}
function __toCanonicalCgt(gt) {
  if (gt === null || typeof gt !== "object") return gt;
  // A holder (`@X`, through a parameter) is of type Holder<X|1>.
  const ofHolder = gt.type === void 0 && gt.classifierGenericType !== void 0;
  if (ofHolder) {
    gt = gt.classifierGenericType;
  }
  const t0 = gt.type;
  const tp0 = t0 && typeof t0 === "object" ? typeof t0.path === "string" ? t0.path : typeof t0.__purePath === "string" ? t0.__purePath : void 0 : void 0;
  const isHolderType = tp0 === "platform::pure::metamodel::valuespecification::GenericTypeAndMultiplicityHolder"
    || (ofHolder && typeof tp0 === "string" && /^platform::pure::metamodel::valuespecification::\w+GenericTypeAndMultiplicityHolder$/.test(tp0));
  if (isHolderType && Array.isArray(gt.typeArguments) && gt.typeArguments.length > 0) {
    gt = gt.typeArguments[0];
  }
  const t = gt.type;
  if (t === null || typeof t !== "object") return gt;
  const tp = typeof t.path === "string" ? t.path : typeof t.__purePath === "string" ? t.__purePath : void 0;
  if (typeof tp !== "string") return gt;
  if (__pureTypeOf(t) === "platform::pure::metamodel::type::Class") {
    __requireArguments(tp, "type", t.typeParameters, gt.typeArguments);
    __requireArguments(tp, "multiplicity", t.multiplicityParameters, gt.multiplicityArguments);
  }
  if (!tp.startsWith("platform::pure::metamodel::")) return gt;
  // Only canonicalize a BARE (argument-less) generic type to the optimization
  // singleton — a parameterized one (e.g. Property<Owner, Value|mul>) must keep
  // its type/multiplicity arguments, which the singleton doesn't carry.
  const tas = gt.typeArguments, mas = gt.multiplicityArguments;
  if ((Array.isArray(tas) && tas.length > 0) || (Array.isArray(mas) && mas.length > 0)) return gt;
  return __pureResolve("platform::pure::metamodel::type::generics::optimization::GenericType_" + tp.split("::").join("_"));
}
// elementToPath(element[, separator]) — Truffle ElementToPathNode parity: the
// root's path is '', and a separator other than '::' replaces every '::'.
function __elementToPath(v, separator) {
  const path = __pathOf(v);
  if (typeof path !== "string") return path;
  if (path === "" || path === "::") return "";
  return separator === undefined || separator === "::" ? path : path.split("::").join(String(separator));
}
// elementPath(element) — Truffle ElementPathNode parity: the ancestry chain,
// outermost first. The canonical root ('::' / '') is omitted; an ephemeral
// parentless package (`^Package(name='Other')`) is a real entry and is kept.
function __elementPath(v) {
  const out = [];
  for (let pe = v; pe !== undefined && pe !== null && typeof pe === "object"; pe = __pdo(pe).package) {
    const name = __pdo(pe).name;
    const path = __pathOf(pe);
    if (typeof name === "string" && name !== "" && path !== "" && path !== "::") out.push(pe);
  }
  return out.reverse();
}
// __purePath is the element's path only for canonical (registered) elements.
// Address-scheme stubs — dynamic compileSource results (`__dyn::<n>$elements/0`),
// injected graphs (`__local::…`), and sub-element addresses (`…$properties/0`) —
// carry an ADDRESS there instead.
function __canonicalPurePath(v) {
  const p = v.__purePath;
  return typeof p === "string" && p.indexOf("$") < 0 && !p.startsWith("__dyn::") && !p.startsWith("__local::")
    ? p : undefined;
}
// The raw path of an element ('::' for the canonical root), before
// elementToPath's normalization.
function __pathOf(v) {
  if (typeof v === "string") return v;
  // A function passed by reference is a translated arrow tagged with its path (`__lambda`).
  if (typeof v === "function") return __canonicalPurePath(v) ?? v;
  if (v && typeof v === "object") {
    // Pointers carry their canonical path in `path`; registered elements in
    // __purePath.
    if (typeof v.path === "string") return v.path;
    const canonical = __canonicalPurePath(v);
    if (canonical !== undefined) return canonical;
    // Self-describing source element (parsed/constructed, no stored path):
    // derive the path from package::name. `name` is already the path's last
    // segment (the signature-mangled name for functions).
    if (typeof v.name === "string") {
      if (v.name === "::") return "::";
      const parent = v.package;
      if (parent === undefined || parent === null) return v.name;
      // A parentless package is a root: it names itself but adds nothing to
      // its children's paths — `^Profile(name='X', package=^Package(name='p',
      // package=^Package(name='Other')))` is 'p::X' whatever the root is called.
      const parentPath = __isRootPackage(parent) ? "" : __pathOf(parent);
      return parentPath && parentPath !== "::" ? parentPath + "::" + v.name : v.name;
    }
  }
  return v;
}
function __isRootPackage(p) {
  if (p === null || typeof p !== "object") return false;
  if (typeof p.path === "string") return p.path === "" || p.path === "::";
  const canonical = __canonicalPurePath(p);
  if (canonical !== undefined) return canonical === "" || canonical === "::";
  return p.package === undefined || p.package === null;
}
// Coerce a value into a to-many (array) representation. Pure auto-wraps a [1]
// value assigned to a [*] field; the translator emits __toMany around to-many
// constructor field initializers so a single value becomes a 1-element array
// (idempotent: arrays pass through, empty/undefined -> []).
// Unescape a Pure string literal (mirrors ValueSpecificationCompiler.unescapePureString):
// \' \" \\ \n \t \r \b \f \0 and \uXXXX (1-4 hex); unknown escapes keep the backslash.
function __unescapePureString(s) {
  if (s.indexOf("\\") < 0) return s;
  let sb = "";
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    if (c === "\\" && i + 1 < s.length) {
      const next = s[i + 1];
      if (next === "'") { sb += "'"; i++; }
      else if (next === "\\") { sb += "\\"; i++; }
      else if (next === "n") { sb += "\n"; i++; }
      else if (next === "t") { sb += "\t"; i++; }
      else if (next === "r") { sb += "\r"; i++; }
      else if (next === "b") { sb += "\b"; i++; }
      else if (next === "f") { sb += "\f"; i++; }
      else if (next === '"') { sb += '"'; i++; }
      else if (next === "0") { sb += "\u0000"; i++; }
      else if (next === "u") {
        let hs = i + 2, he = hs;
        while (he < s.length && he - hs < 4 && /[0-9a-fA-F]/.test(s[he])) he++;
        if (he > hs) { sb += String.fromCharCode(parseInt(s.slice(hs, he), 16)); i = he - 1; }
        else sb += c;
      } else sb += c;
    } else sb += c;
  }
  return sb;
}
// Normalize a Pure date literal (mirrors StringNatives.normalizePureDate):
// zero-pad components; for DateTimes with a timezone offset, convert to UTC.
function __zeroPadDate(datePart) {
  // A year before 0 keeps its sign: it is no separator.
  if (datePart.startsWith("-")) return "-" + __zeroPadDate(datePart.slice(1));
  const p = datePart.split("-");
  const pad = (x) => x.length < 2 ? "0" + x : x;
  if (p.length >= 3) return p[0] + "-" + pad(p[1]) + "-" + pad(p[2]);
  if (p.length === 2) return p[0] + "-" + pad(p[1]);
  return datePart;
}
function __normalizePureDate(dateStr) {
  if (dateStr == null) return dateStr;
  const tIdx = dateStr.indexOf("T");
  if (tIdx < 0) return __zeroPadDate(dateStr);
  if (dateStr.startsWith("-")) return "-" + __normalizePureDate(dateStr.slice(1));
  try {
    const datePart = dateStr.slice(0, tIdx);
    const timeAndTz = dateStr.slice(tIdx + 1);
    const tzIdx = Math.max(timeAndTz.lastIndexOf("+"), timeAndTz.lastIndexOf("-"));
    let timePart = timeAndTz, tzStr = null;
    if (tzIdx > 0) { timePart = timeAndTz.slice(0, tzIdx); tzStr = timeAndTz.slice(tzIdx); }
    const dp = datePart.split("-");
    let year = parseInt(dp[0], 10), month = dp.length > 1 ? parseInt(dp[1], 10) : 1, day = dp.length > 2 ? parseInt(dp[2], 10) : 1;
    const tp = timePart.split(":");
    let hour = parseInt(tp[0], 10), minute = tp.length > 1 ? parseInt(tp[1], 10) : 0;
    const hasSeconds = tp.length > 2;
    let second = 0, fracStr = "";
    if (hasSeconds) {
      const sec = tp[2], dot = sec.indexOf(".");
      if (dot >= 0) { second = parseInt(sec.slice(0, dot), 10); fracStr = sec.slice(dot); }
      else second = parseInt(sec, 10);
    }
    if (tzStr != null) {
      const sign = tzStr[0] === "-" ? -1 : 1;
      const offMin = sign * (parseInt(tzStr.slice(1, 3), 10) * 60 + (tzStr.length > 3 ? parseInt(tzStr.slice(3, 5), 10) : 0));
      if (offMin !== 0) {
        const d = new Date(Date.UTC(year, month - 1, day, hour, minute, second) - offMin * 60000);
        year = d.getUTCFullYear(); month = d.getUTCMonth() + 1; day = d.getUTCDate();
        hour = d.getUTCHours(); minute = d.getUTCMinutes(); second = d.getUTCSeconds();
      }
    }
    const p2 = (n) => String(n).padStart(2, "0");
    let sb = String(year).padStart(4, "0") + "-" + p2(month) + "-" + p2(day) + "T" + p2(hour);
    // One written to the hour stays to the hour.
    if (tp.length > 1) sb += ":" + p2(minute);
    if (hasSeconds) sb += ":" + p2(second) + fracStr;
    return sb;
  } catch (e) { return dateStr; }
}
function __toMany(v) {
  if (Array.isArray(v)) return v;
  if (v === undefined || v === null) return [];
  return [v];
}
function __pathToElement(p, sep) {
  const resolved = __metadataPathToElement(p, sep ?? "::");
  if (resolved === null || resolved === void 0) {
    // Message matches the Truffle interpreter's wording — it's part of the
    // cross-platform contract (pinned by the compileSource isolation PCT).
    throw new Error("Element not found: " + p);
  }
  return __pureResolve(resolved);
}
function __lenientPathToElement(p, sep) {
  // [0..1] result -> array representation ([] or [element]); the translator
  // compiles Pure collection ops (head()/->at(0)/->isEmpty) assuming arrays.
  const resolved = __metadataPathToElement(p, sep ?? "::");
  return (resolved === null || resolved === void 0) ? [] : [__pureResolve(resolved)];
}
// is(a, b): the same value. A Pure element has several JS shapes — its translated function, the arrow a function
// passed as a value is (tagged with __purePath), the proxy __pureResolve hands out — so two values with one path are
// one element. A copy (`^$f()`) carries the path too, but is a value of its own (__copy marks it). Two enum values
// are the same when they are of one enumeration and named alike. Anything else: ===.
// What `is` compares a value by: nothing for an empty collection (every empty collection is the same), the element of a
// collection of one, the collection itself otherwise (literal collections are interned, so equal literals are one).
const __NO_VALUES = Object.freeze({});
function __identityOf(v) {
  if (v === undefined || v === null) return __NO_VALUES;
  if (Array.isArray(v)) {
    if (v.length === 0) return __NO_VALUES;
    if (v.length === 1) return __identityOf(v[0]);
  }
  return v;
}
function __is(left, right) {
  const a = __identityOf(left), b = __identityOf(right);
  if (a === b) return true;
  if (a === __NO_VALUES || b === __NO_VALUES || Array.isArray(a) || Array.isArray(b)) return false;
  if (!a || !b || (typeof a !== "object" && typeof a !== "function") || (typeof b !== "object" && typeof b !== "function")) return false;
  const pa = a.__purePath, pb = b.__purePath;
  if (typeof pa === "string" && pa === pb && !a.__isCopy && !b.__isCopy) return true;
  const E = globalThis["platform$pure$metamodel$type$Enum"];
  if (typeof E === "function" && a instanceof E && b instanceof E) {
    return __pureTypeOf(a) === __pureTypeOf(b) && __toString(a.name) === __toString(b.name);
  }
  return false;
}
// identityHash(v): a number equal for the values that __is holds to be the same. An element and an enum value have
// several JS shapes, so they are numbered by their path; any other object is numbered itself.
const __numberedObjects = new WeakMap(), __numberedPaths = new Map();
let __numbered = 0n;
function __numberIn(numbers, key) {
  if (!numbers.has(key)) numbers.set(key, ++__numbered);
  return numbers.get(key);
}
function __identityHash(value) {
  const v = __identityOf(value);
  if (typeof v !== "object" && typeof v !== "function") return BigInt(Array.from(String(v)).reduce((h, c) => (h * 31 + c.codePointAt(0)) | 0, 0));
  if (typeof v.__purePath === "string" && !v.__isCopy) return __numberIn(__numberedPaths, v.__purePath);
  const E = globalThis["platform$pure$metamodel$type$Enum"];
  return typeof E === "function" && v instanceof E ? __numberIn(__numberedPaths, __pureTypeOf(v) + "." + __toString(v.name)) : __numberIn(__numberedObjects, v);
}
function __regexpLike(str, pat, flags) {
  let f = "";
  const arr = Array.isArray(flags) ? flags : [flags];
  for (const v of arr) {
    const n = v && typeof v === "object" && v.name !== void 0 ? String(v.name) : String(v);
    const last = n.split(".").pop();
    if (last === "CASE_INSENSITIVE") f += "i";
    else if (last === "MULTILINE") f += "m";
    else if (last === "NON_NEWLINE_SENSITIVE") f += "s";
  }
  return __regexp(pat, f).test(str);
}
const __P = "platform::pure::metamodel::type::primitives::";
function __pureTypeOf(v) {
  if (v === void 0 || v === null) return void 0;
  if (typeof v === "bigint") return __P + "Integer";
  if (v instanceof Big) return __P + "Decimal";
  if (typeof v === "number") return __P + "Float";
  if (typeof v === "string") return __P + "String";
  if (typeof v === "boolean") return __P + "Boolean";
  if (__isTime(v)) return __P + "StrictTime";
  if (v instanceof Date) return __P + (v.__fmt && String(v.__fmt).indexOf("T") >= 0 ? "DateTime" : "StrictDate");
  if (v instanceof Uint8Array) return __P + "Binary";
  if (typeof v === "object") {
    const cgt = v.classifierGenericType;
    if (cgt && cgt.type) return cgt.type.__purePath ?? cgt.type.path;
    if (typeof v.__purePath === "string") return v.__purePath;
  }
  return void 0;
}
function __directSupertypes(path) {
  const out = [];
  const cls = __pureResolve(path);
  for (const g of __asArr(cls && cls.generalizations)) {
    const gt = g && g.general && g.general.type;
    const p = gt && (gt.__purePath ?? gt.path);
    if (p) out.push(p);
  }
  return out;
}
// The type all these paths share: the nearest super type of the first the others have too.
function __commonAncestor(paths) {
  const ANY = "platform::pure::metamodel::type::Any";
  const [first, ...others] = [...new Set(paths.map((p) => p ?? ANY))];
  return others.length === 0 ? first : __linearization(first).find((t) => others.every((o) => o === t || __metadataSubtypeOf(o, t))) ?? ANY;
}
function __commonType(coll) {
  const arr = __asArr(coll);
  return arr.length === 0 ? "platform::pure::metamodel::type::Any" : __commonAncestor(arr.map(__pureTypeOf));
}
function __checkConstraint(ok, name, owner, msgFn) {
  if (ok) return;
  const m = msgFn ? msgFn() : void 0;
  throw new Error("Constraint :[" + name + "] violated in the Class " + owner + (m !== void 0 ? ", Message: " + m : ""));
}
function __throwAssocImmutability(className, propName) {
  throw new Error("Immutability violation: association property '" + propName + "' on '" + className + "' must be instantiated within the new/copy expression. Use `" + propName + " = ^Type(...)`, `" + propName + " = ^$x()`, or `" + propName + " = []`.");
}
let __nextEpoch = 0;
let __epochDepth = 0;
let __currentEpoch = -1;
// What `^X(...)` made within the outermost construction, of classes with association properties: once that one is
// complete, both ends of every association are set, and each has as many values as they say.
let __made = [];
const __simpleName = (path) => path.split("::").pop();
function __tooManyValues(path, property, bounds, count) {
  return new Error("Error instantiating the type '" + __simpleName(path) + "'. The property '" + property
    + "' has a multiplicity range of [" + bounds + "] when the given list has a cardinality equal to " + count);
}
// `ends`: the bounds ("1", "0..1", "1..*") of each association property that has no default value.
function __checkAssociations({ object, path, ends }) {
  const missing = Object.entries(ends).filter(([property, bounds]) => {
    const count = __asArr(object[property]).length;
    const [lower, upper = lower] = bounds.split("..");
    if (upper !== "*" && count > Number(upper)) throw __tooManyValues(path, property, bounds, count);
    return count < Number(lower);
  });
  if (missing.length > 0) {
    throw new Error("Error instantiating class '" + __simpleName(path) + "'.  The following properties have multiplicity violations: "
      + missing.map(([property, bounds]) => "'" + property + "' requires " + bounds + (bounds === "1" ? " value" : " values") + ", got "
        + __asArr(object[property]).length).join(", "));
  }
}
function __ctorScope(build, path, ends) {
  const fresh = __epochDepth === 0;
  if (fresh) __currentEpoch = __nextEpoch++;
  __epochDepth++;
  try {
    const v = build();
    __tagEpoch(v, __currentEpoch);
    if (ends !== void 0) __made.push({ object: v, path, ends });
    if (fresh) __made.forEach(__checkAssociations);
    return __guardPointer(v);
  } finally {
    __epochDepth--;
    if (fresh) __made = [];
  }
}
// Pointer instances (`^ClassPointer(path = ...)`) are opaque until resolved:
// only the pointer-native slots are readable. Reading any property the pointer
// inherits from its element class throws, exactly as Truffle's PureDynamicObject
// (isPointerNativeSlot) and bootstrap's PointerAccessGuard do. Only declared
// Pure property names are guarded, so runtime-internal reads pass through.
const __POINTER_NATIVE_SLOTS = new Set(["path", "element", "classifierGenericType", "generalizations"]);
const __POINTER_GENERIC_TYPE = "GenericType_platform_pure_metamodel_pointer_";
function __pointerClassOf(v) {
  if (v === null || typeof v !== "object" || Array.isArray(v)) return undefined;
  const cgt = v.classifierGenericType;
  if (cgt === undefined || cgt === null) return undefined;
  if (typeof cgt.__purePath === "string") {
    const i = cgt.__purePath.indexOf(__POINTER_GENERIC_TYPE);
    return i < 0 ? undefined : "platform::pure::metamodel::pointer::" + cgt.__purePath.slice(i + __POINTER_GENERIC_TYPE.length);
  }
  const tp = cgt.type && cgt.type.__purePath;
  return typeof tp === "string" && tp.startsWith("platform::pure::metamodel::pointer::") ? tp : undefined;
}
function __guardPointer(v) {
  const cls = __pointerClassOf(v);
  if (cls === undefined) return v;
  const guarded = __classPropertyNames(cls);
  return new Proxy(v, {
    get(target, key, receiver) {
      if (typeof key === "string" && guarded.has(key) && !__POINTER_NATIVE_SLOTS.has(key)) {
        throw new Error("Unresolved pointer access: " + cls + "." + key
          + " — pointer reached a non-pointer-native slot read. compile() should resolve every pointer via resolveAndReturnGraph before returning; check whether a producer skipped the boundary");
      }
      return Reflect.get(target, key, receiver);
    },
  });
}
function __tagEpoch(obj, epoch) {
  if (obj === null || typeof obj !== "object" || Array.isArray(obj)) return;
  if (obj.__epoch === void 0) {
    try {
      Object.defineProperty(obj, "__epoch", { value: epoch, enumerable: false, configurable: true, writable: true });
    } catch {
    }
  }
}
// The generic type an instance of `gt` is the class at `owner` by: `gt` itself, or the `X(3)` of the class it extends.
function __genericTypeAs(gt, owner) {
  const path = gt && gt.type && (gt.type.__purePath ?? gt.type.path);
  if (!path || path === owner) return path ? gt : void 0;
  const type = __pureResolve(path);
  return __asArr(type && type.generalizations).map((g) => __genericTypeAs(g.general, owner)).find((found) => found !== void 0);
}
function __readTypeVar(self, owner, i) {
  const cgt = (self && self.classifierGenericType) ?? { type: __pureResolve(__pureTypeOf(self)) };
  const given = __genericTypeAs(cgt, owner);
  const tvv = given && given.typeVariableValues;
  if (!Array.isArray(tvv) || i >= tvv.length) return void 0;
  const slot = tvv[i];
  if (slot === null || slot === void 0) return slot;
  if (__pureTypeOf(slot) === "platform::pure::metamodel::valuespecification::AtomicValue") return slot.value;
  if (typeof slot === "object" && Array.isArray(slot.values)) {
    return slot.values.length === 1 ? slot.values[0] : slot.values;
  }
  return slot;
}
function __castLeaf(p) {
  return p ? String(p).split("::").pop() : "?";
}
// What JavaScript holds for a value of a primitive type, which says at once that it is one.
const __PRIMITIVE_TYPEOF = new Map(Object.entries({ String: "string", Integer: "bigint", Float: "number", Boolean: "boolean" })
  .map(([name, type]) => ["platform::pure::metamodel::type::primitives::" + name, type]));
// `value`, when it has as many values as the cast asks for (`cast(@Integer|1)`): the value itself for one.
function __castCount(value, lower, upper) {
  __checkCount(value, lower, upper);
  return lower === 1 && upper === 1 ? __asArr(value)[0] : value;
}
// `cast(@T|m)`, m standing for the count of `witness`.
function __castCountOf(value, witness) {
  const count = __asArr(witness).length;
  __checkCount(value, count, count);
  return value;
}
function __checkCount(value, lower, upper) {
  const count = __asArr(value).length;
  if (count < lower || (upper !== void 0 && count > upper)) {
    throw new Error("Cast exception: multiplicity violation — value count " + count + " does not fit [" + lower + ".." + (upper ?? "*") + "]");
  }
}
// `cast($holder)`: to the type and the multiplicity a held `@X|m` names.
function __castHeld(value, holder) {
  const held = holder.genericType ?? holder.classifierGenericType;
  const path = __typePath(__asArr(held.typeArguments)[0]?.type);
  __asArr(held.multiplicityArguments).map(__boundsOf).forEach(({ lower, upper }) => __checkCount(value, lower, upper));
  // As for a type written in the cast: a class of the metamodel is not checked.
  const checked = path && (!path.startsWith("platform::pure::metamodel::") || path.startsWith("platform::pure::metamodel::type::primitives::"));
  return checked ? __cast(value, path) : value;
}
function __cast(value, targetPath) {
  if (value === void 0 || value === null) return value;
  const primitive = __PRIMITIVE_TYPEOF.get(targetPath);
  if (primitive !== void 0 && typeof value === primitive) return value;
  if (Array.isArray(value)) {
    for (const e of value) __cast(e, targetPath);
    return value;
  }
  if (__instanceOf(value, { path: targetPath })) return value;
  const vtPath = __pureTypeOf(value);
  if (vtPath && __metadataSubtypeOf(targetPath, vtPath)) return value;
  throw new Error("Cast exception: " + __castLeaf(vtPath) + " cannot be cast to " + __castLeaf(targetPath));
}
// cast(@T) in a default, a qualified property or a constraint of the class `declaringPath`, computed for
// `owner`: T is what owner's type arguments bind it to — String for a Box<T> built as Box<String>, and
// through its generalizations for a subclass, String for a StringBox (extends Box<String>). An object
// built with a raw class binds nothing: the value passes, as a cast to a type parameter with no witness does.
function __castToClassTypeParameter(value, owner, declaringPath, name) {
  const cgt = owner !== void 0 && owner !== null && typeof owner === "object" ? owner.classifierGenericType : void 0;
  const typePath = cgt ? __typePath(cgt.type) : void 0;
  const bindings = typePath ? __classTypeBindingsAs(typePath, __asArr(cgt.typeArguments).map((a) => __typePath(a.type)), declaringPath) : void 0;
  const path = bindings ? bindings.get(name) : void 0;
  return path === void 0 ? value : __cast(value, path);
}
function __typePath(t) {
  return t ? t.__purePath ?? t.path : void 0;
}
// The type parameters of the class `typePath` bound to `values` (type paths), seen as its ancestor
// `ancestorPath`: walked up its generalizations, each parent's type arguments read through the bindings
// below it (Box<U> under a RenamedBox<Integer> is Box<Integer>). Undefined when it is not an ancestor.
function __classTypeBindingsAs(typePath, values, ancestorPath) {
  const cls = __pureResolve(typePath);
  if (cls === void 0 || cls === null) return void 0;
  const own = new Map();
  __asArr(cls.typeParameters).forEach((p, i) => { if (values[i] !== void 0) own.set(p.name, values[i]); });
  if (typePath === ancestorPath) return own;
  return __asArr(cls.generalizations)
    .map((g) => {
      const general = g.general;
      const parentPath = general ? __typePath(general.type) : void 0;
      if (parentPath === void 0) return void 0;
      const parentValues = __asArr(general.typeArguments).map((a) => {
        const t = a.type;
        const isParameter = t && String(__pureTypeOf(t) ?? "").endsWith("TypeParameter");
        return isParameter ? own.get(t.name) : __typePath(t);
      });
      return __classTypeBindingsAs(parentPath, parentValues, ancestorPath);
    })
    .find((b) => b !== void 0);
}
const __resolveCache = {};
// A registered element's property values, read once and kept: every read is the same collection (is.pure). The
// module registry drops them when what an address names can have changed (__forgetMetadataReads).
const __metadataReads = new Map();
function __forgetMetadataReads(path) {
  if (path === void 0) __metadataReads.clear(); else __metadataReads.delete(path);
  __linearizations.clear();
}
// The paths of a type and of its super types, the nearest first, in the order the compiler has them (C3): what is looked for in
// them is taken from the first which has it. Kept by type.
const __linearizations = new Map();
function __linearization(path) {
  const known = __linearizations.get(path);
  if (known !== void 0) return known;
  const parents = __directSupertypes(path);
  const order = [path, ...__mergeOrders([...parents.map(__linearization), parents])];
  __linearizations.set(path, order);
  return order;
}
function __mergeOrders(orders) {
  const left = orders.filter((o) => o.length > 0);
  if (left.length === 0) return [];
  // the first head no other order has further on; orders which contradict each other are refused by the compiler
  const next = left.map((o) => o[0]).find((head) => left.every((o) => o.indexOf(head) < 1)) ?? left[0][0];
  return [next, ...__mergeOrders(left.map((o) => o.filter((t) => t !== next)))];
}
const __OPT_CGT_PREFIX = "platform::pure::metamodel::type::generics::optimization::GenericType_";
const __OPT_DEFAULTS = {
  typeArguments: () => [],
  multiplicityArguments: () => [],
  typeVariableValues: () => [],
  __equalityKeys: () => []
};
// The accessor the class of a pdb-backed element declares for `name`, or null when this host has not loaded that class.
function __declaredAccessor(element, name) {
  try {
    const cgt = element.classifierGenericType;
    const t = cgt && cgt.type;
    const path = t && (typeof t.__purePath === "string" ? t.__purePath : typeof t.path === "string" ? t.path : void 0);
    const Cls = typeof path === "string" ? globalThis[path.split("::").join("$")] : void 0;
    const accessor = typeof Cls === "function" ? Cls.prototype[name] : void 0;
    return typeof accessor === "function" ? accessor : null;
  } catch (e) {
    return null;
  }
}
function __pureResolve(address) {
  const hit = __resolveCache[address];
  if (hit !== void 0) return hit;
  // Lazily created: only elements someone actually calls an accessor on pay for the map.
  let accessors;
  const canonical = address.indexOf("$") < 0 && !address.startsWith("__dyn::") && !address.startsWith("__local::");
  const isOptCgt = address.startsWith(__OPT_CGT_PREFIX);
  const optTarget = isOptCgt ? address.substring(__OPT_CGT_PREFIX.length).replace(/_/g, "::") : null;
  const p = new Proxy({ __purePath: address, path: address }, {
    get(_target, prop) {
      if (typeof prop !== "string") return void 0;
      if (prop === "__purePath") return address;
      // `path` mirrors the class-ref `{path}` shape and equals the address
      // only for canonical (registered) elements. Address-scheme stubs
      // (`__dyn::…`, `__local::…`, `…$sub/addresses`) must NOT leak their
      // address as a path — M3 elements carry no literal `path` property
      // (paths are derived from package::name), so answer undefined and let
      // callers (e.g. __elementToPath) derive the real path.
      if (prop === "path") {
        return (address.indexOf("$") < 0
                && !address.startsWith("__dyn::")
                && !address.startsWith("__local::")) ? address : void 0;
      }
      // JS-internal markers (__mapEntries, __isDec, __equalityKeys, …) are never
      // Pure properties; never route them through the metadata globals.
      if (prop.startsWith("__")) return void 0;
      if (__reservedProxyProps.has(prop)) return void 0;
      // A GENERATED ACCESSOR on a pdb-backed element. Every translated class declares `_<name>()`
      // for each of its properties, and a caller holding a graph object has no way to know whether
      // that object came out of a pdb (this proxy) or was built by the compiler (a class instance).
      // Answering the same call here makes the accessor API uniform across both.
      //
      // Read-only: a pdb element is immutable and Pure mutates nothing — `^$x(...)` copies through
      // __copy — so a write is a bug worth naming rather than silently dropping.
      if (prop.length > 1 && prop.charCodeAt(0) === 95 && prop.charCodeAt(1) !== 95) {
        // MEMOIZED per element. A `get` trap that built the function fresh each time would allocate
        // a closure on every single `el._name()` — the trap fires per access, unlike a prototype
        // method, which is looked up once and shared by every instance of the class.
        if (accessors === void 0) accessors = new Map();
        const hit = accessors.get(prop);
        if (hit !== void 0) return hit;
        const slot = prop.slice(1);
        // The read is the one the element's class declares, when this host has loaded it: a property of many
        // reads as an array there whatever the slot holds (__heldMany), and has to here too, since translated
        // code calls the array's own methods on what it is given.
        let declared;
        const fn = function (...args) {
          if (args.length === 0) {
            if (declared === void 0) declared = __declaredAccessor(p, prop);
            return declared === null ? p[slot] : declared.call(p);
          }
          throw new Error("Cannot set " + slot + " on " + address
            + ": a pdb-backed element is immutable — copy it (`^$x(" + slot + " = ...)`) instead");
        };
        accessors.set(prop, fn);
        return fn;
      }
      try {
        // A registered element's property is read once and kept: every read is the same collection (is.pure) —
        // __rewrapStubs builds a new array each time. Not an address-scheme stub's (`__dyn::…`, `__local::…`,
        // `…$…`): its address may come to name another element.
        const kept = __metadataReads.get(address);
        if (kept !== void 0 && kept.has(prop)) return kept.get(prop);
        const value = __rewrapStubs(__metadataRead(address, prop));
        if (canonical) {
          // Frozen: shared by every read, never a list one may grow in place (__growable).
          if (Array.isArray(value)) Object.freeze(value);
          let reads = __metadataReads.get(address);
          if (reads === void 0) { reads = new Map(); __metadataReads.set(address, reads); }
          reads.set(prop, value);
        }
        return value;
      } catch (e) {
        if (isOptCgt && /unknown element/.test(String(e?.message ?? ""))) {
          if (prop === "type") return __pureResolve(optTarget);
          const def = __OPT_DEFAULTS[prop];
          if (def) return def();
        }
        throw e;
      }
    }
  });
  __resolveCache[address] = p;
  return p;
}
// `new($type)` — the REFLECTION form of construction, where the class is known only at run time.
// The static form emits `new X()._a(1)`; here the path comes out of the supplied GenericType, so the
// class global is looked up under the same mangled name the translator emits for it.
//
// Without this the reflection form produced a bare `{ classifierGenericType }` literal, and anything
// copied from it stayed a plain object: the resolved Property that
// platform::pure::compiler::helper::property::resolveProperty returns was the one part of a compiled
// graph that was not an instance of its own class, so none of its accessors resolved.
function __newByType(cgt) {
  const t = cgt && cgt.type;
  const path = t && (typeof t.__purePath === "string" ? t.__purePath
                   : typeof t.path === "string" ? t.path : void 0);
  let Cls = typeof path === "string" ? globalThis[path.split("::").join("$")] : void 0;
  if (typeof Cls !== "function") {
    // The type may be an ENUMERATION, whose global is a const object of its values rather than a
    // constructor — and an enumeration built at RUN TIME has no path to look up at all. Either way
    // the value being created is an enum value, and every enum value is an instance of
    // platform::pure::metamodel::type::Enum.
    const tcgt = t && t.classifierGenericType && t.classifierGenericType.type;
    const tPath = tcgt && (tcgt.__purePath !== void 0 ? tcgt.__purePath : tcgt.path);
    if (tPath === "platform::pure::metamodel::type::Enumeration" || (Cls && typeof Cls === "object")) {
      Cls = globalThis["platform$pure$metamodel$type$Enum"];
    }
  }
  if (typeof Cls !== "function") return { classifierGenericType: cgt };
  const out = Object.create(Cls.prototype);
  out.classifierGenericType = cgt;
  return out;
}
// The same with key expressions known only at run time (`new($holder, $keys)`): each value is stored as its property
// holds it, an array for a property of many and the value itself for any other.
function __newByTypeWithKeys(cgt, keys) {
  const out = __newByType(cgt);
  __toMany(keys).forEach((k) => {
    const values = __toMany(k.expression);
    out[k.name] = __propertyShapeOf(out, k.name) === "many" || values.length > 1 ? __stored(values) : values[0];
  });
  return out;
}
// A `classifierGenericType` object IS a GenericTypeValue, so make it an instance of that class —
// otherwise it is one of the last values in a compiled graph answering no accessor.
//
// The class is looked up at run time rather than emitted as a bare `new meta$...GenericTypeValue()`
// because the STANDALONE PARSER loads neither the compiler's metamodel module nor its classes: a
// bare identifier there is a ReferenceError, which is exactly how the grammar corpus failed
// ("platform$pure$metamodel$type$generics$GenericTypeValue is not defined"). Where the class is absent
// this falls back to the plain self-describing object, which is all this ever was.
//
// `slots` carries runtime-internal keys too (`__equalityKeys`), which have no accessor to chain —
// the single underscore belongs to generated accessors — so they are assigned with everything else.
// A construction whose class the TRANSLATOR could not name. `^X(...)` normally emits `new X()._a(1)`,
// but the static type is not always there to read: the translated-JavaScript test adapter
// canonicalises the function first, and a canonicalised holder has lost it. The classifier the literal
// carries is then the only thing left to go on, so the class is resolved from it here — and when it
// genuinely is not loaded, the plain object comes back, which is all this used to be.
//
// Without this, such an instance answered no accessor: `p._lastName is not a function`, from
// platform::extensions::language::javascript::translation's own test suite.
// An object just built holds the override it is made with.
function __withOverride(object, override) {
  object.elementOverride = override;
  return __readThroughOverride(object);
}
// An object made with a getter override reads through it every property of its class it has no value for, given or by
// default: a getter on the object, not enumerable (it is not one of its values), replaced by what the property is set to.
function __readThroughOverride(object) {
  if (!Object.hasOwn(object, "elementOverride")) return object;
  const override = object.elementOverride;
  if (!__instanceOf(override, { path: "platform::pure::metamodel::type::GetterOverride" })) return object;
  const path = __pureTypeOf(object);
  __classPropertyNames(path).forEach((name) => {
    if (name in object || name in __propertiesOfAny) return;
    const getter = __asArr(__propertyShapeOf(object, name) === "many" ? override.getterOverrideToMany : override.getterOverrideToOne)[0];
    if (getter === void 0) return;
    Object.defineProperty(object, name, {
      get() { return __eval(getter, this, __classProperty(path, name)); },
      set(value) { __defineOwn(this, name, value); },
      enumerable: false,
      configurable: true
    });
  });
  return object;
}
const __propertiesOfAny = { elementOverride: true, classifierGenericType: true, sourceInformation: true };
// A property of a class, its own or inherited, by name: the nearest.
function __classProperty(classPath, name) {
  return __linearization(classPath)
    .flatMap((path) => { const cls = __pureResolve(path); return [...__asArr(cls.properties), ...__asArr(cls.propertiesFromAssociations)]; })
    .find((p) => p.name === name);
}
// An object just built whose class is known only at run time, its constraints checked (those of a class written in the
// code are checked there).
function __checked(object) {
  const check = object.constructor && object.constructor.__checkConstraints;
  if (check !== void 0 && !__hasConstraintsManager(object)) check(object);
  return object;
}
// Whether an object was made with a constraints manager: its constraints are the manager's to check.
function __hasConstraintsManager(object) {
  return object !== null && typeof object === "object" && Object.hasOwn(object, "elementOverride")
    && object.elementOverride != null && __asArr(object.elementOverride.constraintsManager).length > 0;
}

function __newOfSlots(slots) {
  const cgt = slots.classifierGenericType;
  const out = __newByType(cgt);
  // NO SILENT FALLBACK here. Every Pure class is translated and every host that runs user code loads
  // it, so an unresolvable class is a build problem — and a plain object would hide it until some
  // later read failed with `x._p is not a function`, which is a much worse error than this one.
  // (`__newOf`/`__newCgt` do degrade gracefully, deliberately: the lean parser host builds protocol
  // values with none of the compiler's classes loaded, and a plain object is correct there.)
  if (Object.getPrototypeOf(out) === Object.prototype) {
    const t = cgt && cgt.type;
    throw new Error("cannot construct: no translated class for "
      + ((t && (t.__purePath ?? t.path)) ?? "an unknown classifier")
      + " — the class is missing from this host's generated modules");
  }
  return Object.assign(out, slots);
}
function __newCgt(slots) {
  return __newOf("platform$pure$metamodel$type$generics$GenericTypeValue", slots);
}
// Build an instance of a translated class named at run time, falling back to the plain slots object
// when that class is not loaded in this host.
//
// Every helper in here that RETURNS a Pure-classed value goes through this (pair, tryEval's
// TryResult/Error, the variant List, …). Translated code reads a scalar Class-typed receiver through
// its accessor, so a value this library synthesises as a bare literal would answer no accessor —
// `acc._first is not a function`, raised deep inside the compiler, far from here. Shared by every emission that has to name a class in
// code which may run in the standalone parser, where none of the compiler's classes exist.
function __newOf(mangled, slots) {
  const Cls = globalThis[mangled];
  if (typeof Cls !== "function") return __withAccessors(slots);
  return Object.assign(Object.create(Cls.prototype), slots);
}
// The prototype of a value whose class is not loaded in this host: it answers the generated accessors (`_type()`
// reads `type`, `_type(v)` sets it) as an instance of the class would — translated code reads a Class-typed value
// through them, whichever way the value was built. A prototype, not a wrapper, so the value keeps its identity.
// What a property of the class of `object` holds, by its name: "many", "optional", or "one"; undefined when the
// class cannot be told or is not in the metadata. Kept by class.
const __propertyShapesCache = new Map();
function __propertyShapeOf(object, name) {
  try {
    const cgt = object.classifierGenericType;
    const t = cgt && cgt.type;
    const path = t && (typeof t.__purePath === "string" ? t.__purePath : typeof t.path === "string" ? t.path : void 0);
    if (typeof path !== "string") return void 0;
    let shapes = __propertyShapesCache.get(path);
    if (shapes === void 0) { shapes = __propertyShapes(path); __propertyShapesCache.set(path, shapes); }
    return shapes.get(name);
  } catch (e) {
    return void 0;
  }
}
function __propertyShapes(classPath) {
  const shapes = new Map();
  const bound = (b) => (b === void 0 || b === null || b.value === void 0 || b.value === null ? void 0 : Number(__asArr(b.value)[0]));
  __linearization(classPath).forEach((path) => {
    const cls = __pureResolve(path);
    [...__asArr(cls.properties), ...__asArr(cls.propertiesFromAssociations)].forEach((p) => {
      const m = p && p.multiplicity;
      if (!p || typeof p.name !== "string" || shapes.has(p.name) || m === void 0 || m === null || (m.lowerBound === void 0 && m.upperBound === void 0)) return;
      const lower = bound(__asArr(m.lowerBound)[0]);
      const upper = bound(__asArr(m.upperBound)[0]);
      shapes.set(p.name, upper === void 0 || upper > 1 ? "many" : lower === 1 ? "one" : "optional");
    });
  });
  return shapes;
}
const __accessorPrototype = new Proxy(Object.create(Object.prototype), {
  get(target, prop, receiver) {
    if (typeof prop === "string" && prop.length > 1 && prop.charCodeAt(0) === 95 && prop.charCodeAt(1) !== 95) {
      const field = prop.substring(1);
      return function (value) {
        // A read gives what the accessor the class declares would: an array for a property of many, the value or
        // undefined for an optional one. The class is not loaded here, so its properties are asked of the metadata.
        if (arguments.length === 0) {
          const shape = __propertyShapeOf(receiver, field);
          return shape === "many" ? __heldMany(receiver[field]) : shape === "optional" ? __heldOptional(receiver[field]) : __held(receiver[field]);
        }
        receiver[field] = __stored(value);
        return receiver;
      };
    }
    return Reflect.get(target, prop, receiver);
  }
});
globalThis.__accessorPrototype = __accessorPrototype;
function __withAccessors(slots) {
  return Object.getPrototypeOf(slots) === Object.prototype ? Object.setPrototypeOf(slots, __accessorPrototype) : slots;
}
function __rewrapStubs(v) {
  if (v === void 0 || v === null) return void 0;
  if (Array.isArray(v)) return v.map(__rewrapStubs);
  if (typeof v === "object" && typeof v.__purePath === "string" && Object.keys(v).length <= 2) {
    return __pureResolve(v.__purePath);
  }
  return v;
}
function __pdo(v) {
  if (typeof v === "function" && typeof v.__purePath === "string") {
    return __pureResolve(v.__purePath);
  }
  return v;
}
function __lambda(fn, syntheticPath, openVars) {
  fn.__purePath = syntheticPath;
  if (openVars !== void 0) fn.__openVars = openVars;
  return fn;
}
function __openVariableValues(lam) {
  const captured = lam && lam.__openVars || {};
  const entries = Object.entries(captured).map(([name, value]) => [name, __newOf("platform$pure$functions$collection$List", { values: __asArr(value) })]);
  return __pmWithEntries(__PM_EMPTY, entries);
}
const __ctorStack = [];
function __ctorAt(depth) {
  return __ctorStack[__ctorStack.length - 1 - depth];
}
function __newObj(base, fill) {
  __ctorStack.push(base);
  try {
    fill(base);
  } finally {
    __ctorStack.pop();
  }
  return base;
}
function __spreadEager(src) {
  if (src === null || typeof src !== "object" || Array.isArray(src)) return src;
  // KEEP THE CLASS. `^$x(k = v)` copies an instance, and a Pure class now translates to a JavaScript
  // class — so a copy has to stay an instance of it rather than decay into an anonymous object on the
  // first `->`. The spread below only carries own properties, which is why the prototype is restored
  // explicitly. A plain object (a metadata-backed element, a map entry) has Object.prototype and is
  // unaffected.
  const proto = Object.getPrototypeOf(src);
  const base = proto === null || proto === Object.prototype ? {} : Object.create(proto);
  __whole(src);
  // The source's own arrays are held by the copy too from now on.
  for (const k of Object.keys(src)) __held(src[k]);
  const out = "__purePath" in src
      ? Object.assign(base, src, { classifierGenericType: src.classifierGenericType })
      : Object.assign(base, src);
  // A property not given a new value holds the same collection (is.pure): no array is copied — nothing changes one.
  if ("__purePath" in src) __carryClassProperties(src, out);
  return out;
}
// A metadata-backed element exposes its properties through reads, not own keys,
// so a spread keeps only {__purePath, path}: `^$fn()` lost name, package,
// expressionSequence, ... Carry every property the element's class declares
// (Pure copy semantics) as a LAZY getter — copying a package must not eagerly
// read its whole subtree. The first read (or a write, e.g. a copy override)
// replaces the getter with a plain data property.
function __carryClassProperties(src, out) {
  const cgt = out.classifierGenericType;
  const t = cgt && cgt.type;
  const classPath = t && (t.__purePath !== void 0 ? t.__purePath : t.path);
  if (typeof classPath !== "string") return;
  const settle = (name, v) => Object.defineProperty(out, name, { value: v, writable: true, enumerable: true, configurable: true });
  for (const name of __classPropertyNames(classPath)) {
    if (name in out) continue;
    Object.defineProperty(out, name, {
      enumerable: true, configurable: true,
      get() { settle(name, src[name]); return out[name]; },
      set(v) { settle(name, v); },
    });
  }
}
// Every property name declared on `classPath` or inherited through its
// generalizations (including association-contributed ones), memoized per class.
const __classPropertyNamesCache = new Map();
function __classPropertyNames(classPath) {
  const cached = __classPropertyNamesCache.get(classPath);
  if (cached !== undefined) return cached;
  const names = new Set();
  const seen = new Set();
  const queue = [classPath];
  while (queue.length) {
    const path = queue.shift();
    if (typeof path !== "string" || seen.has(path)) continue;
    seen.add(path);
    const cls = __pureResolve(path);
    for (const p of [...__asArr(cls.properties), ...__asArr(cls.propertiesFromAssociations)]) {
      if (p && typeof p.name === "string") names.add(p.name);
    }
    for (const g of __asArr(cls.generalizations)) {
      const gt = g && g.general && g.general.type;
      queue.push(gt && (gt.__purePath !== void 0 ? gt.__purePath : gt.path));
    }
  }
  __classPropertyNamesCache.set(classPath, names);
  return names;
}
function __checkCopyAssocImmutability(base, className, propName) {
  if (__epochDepth !== 1) return;
  if (base === null || typeof base !== "object") return;
  const v = base[propName];
  if (v === void 0 || v === null) return;
  const check = (x) => {
    if (x === null || typeof x !== "object") return;
    if (x.__epoch !== void 0 && x.__epoch !== __currentEpoch) {
      __throwAssocImmutability(className, propName);
    }
  };
  if (Array.isArray(v)) for (const o of v) check(o);
  else check(v);
}
// `bounds`: those of the reverse end.
function __bindAssoc(thisObj, otherValue, reverseName, toMany, className, propName, bounds) {
  if (otherValue === void 0 || otherValue === null) return;
  if (Array.isArray(otherValue)) {
    for (const o of otherValue) __bindAssoc(thisObj, o, reverseName, toMany, className, propName, bounds);
    return;
  }
  if (typeof otherValue !== "object") return;
  if (className && propName && otherValue.__epoch !== void 0 && otherValue.__epoch !== __currentEpoch) {
    __throwAssocImmutability(className, propName);
  }
  if (toMany) {
    const cur = otherValue[reverseName];
    const arr = Array.isArray(cur) ? cur : cur === void 0 || cur === null ? [] : [cur];
    // A new collection, never the stored one grown: a read of it before keeps its value (is.pure).
    otherValue[reverseName] = arr.indexOf(thisObj) < 0 ? [...arr, thisObj] : arr;
  } else {
    // Of one value: this one. Another made within the same expression is one too many; one a copy comes with is replaced.
    const existing = __asArr(otherValue[reverseName])[0];
    if (existing !== void 0 && existing !== null && existing !== thisObj && existing.__epoch === __currentEpoch) {
      throw __tooManyValues(__pureTypeOf(otherValue), reverseName, bounds, 2);
    }
    otherValue[reverseName] = thisObj;
  }
}
// A copy is a value of its own even when it carries its source's __purePath: __is reads the mark. Non-enumerable,
// so printing and comparison never see it.
function __markCopy(self) {
  if (self !== null && typeof self === "object") Object.defineProperty(self, "__isCopy", { value: true });
  return self;
}
function __copy(base, overrides) {
  // [x] is x: a native typed T[m] (sort, reverse) gives a one-value array when m is [1].
  if (Array.isArray(base) && base.length === 1) base = base[0];
  if (base?.__isLambdaCopy || (typeof base === "function" && typeof base.__purePath === "string")) return __copyOfLambda(base, overrides);
  return __copyOfObject(base, overrides);
}
function __copyOfObject(base, overrides) {
  const self = __markCopy(__spreadEager(base));
  if (self === null || typeof self !== "object") return self;
  // A copy of an instance an association may point at (its construction tagged it) is one too, built now: a copy
  // written without a scope of its own (constructionNeedsItsScope) is tagged here.
  if (base.__epoch !== void 0) __tagEpoch(self, __epochDepth === 0 ? __nextEpoch++ : __currentEpoch);
  return __readThroughOverride(Object.assign(self, __givenTypeChecked(self, __storedOverrides(overrides))));
}
// A lambda is its JavaScript function, its definition read at its address: a copy is a copy of the definition, called as the lambda is.
// One given another body or other parameters is not at that address: these are translated when it is called
// (hostEvaluateFunctionDefinition), with the variables the lambda captured. Non-enumerable, as the mark of a copy.
function __copyOfLambda(lambda, overrides) {
  const self = __copyOfObject(__pdo(lambda), overrides);
  const code = typeof lambda === "function" ? lambda : lambda.eval;
  const sameCode = !("expressionSequence" in overrides) && !("parameters" in overrides);
  Object.defineProperty(self, "__isLambdaCopy", { value: true });
  Object.defineProperty(self, "__openVars", { value: lambda.__openVars });
  if (sameCode && code !== void 0) Object.defineProperty(self, "eval", { value: code });
  if (!sameCode) delete self.__purePath;
  return self;
}
// What a copy is given, where its type is the one of the class of the object copied: only its arguments may change, as in a new.
function __givenTypeChecked(self, given) {
  const type = self.classifierGenericType?.type;
  if (given.classifierGenericType !== void 0 && type && given.classifierGenericType?.type !== type) __validateCgt(given.classifierGenericType, __typePath(type));
  return given;
}
// -- a field's own array (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md, Fields) ------------------------------------------
// An array an object holds that is not frozen is referenced by nothing but that object: it was stored updatable in place
// (__updatableInPlace) and not read since but by a read the compiler proved holds the only reference to it (__updatableInPlaceRead). Any
// other store, read, or copy freezes it.
class __UpdatableInPlace { constructor(value) { this.value = value; } }
function __updatableInPlace(value) { return new __UpdatableInPlace(value); }
function __updatableInPlaceIf(value, updatableInPlace) { return updatableInPlace ? new __UpdatableInPlace(value) : value; }
// A value being stored: one proved updatable in place is kept as the object's own; any other array may be held by another too.
function __stored(value) {
  if (value instanceof __UpdatableInPlace) return value.value;
  if (Array.isArray(value) && !Object.isFrozen(value)) Object.freeze(value);
  return value;
}
// A value read from an object by an ordinary read: held by the reader too from now on.
function __held(value) {
  if (Array.isArray(value) && !Object.isFrozen(value)) Object.freeze(value);
  return value;
}
// The same for a property of many, which reads as an array whatever its slot holds: nothing, or one bare value.
const __NONE = Object.freeze([]);
function __heldMany(value) {
  if (Array.isArray(value)) {
    if (!Object.isFrozen(value)) Object.freeze(value);
    return value;
  }
  return value === void 0 || value === null ? __NONE : [value];
}
// And for an optional property, which reads as its value or as undefined: a slot may hold it as `[]` or `[value]`
// (what a function returning [0..1] gives) or as null (a decoded element).
function __heldOptional(value) {
  if (Array.isArray(value)) return value.length === 0 ? void 0 : value.length === 1 ? value[0] : __held(value);
  return value === null ? void 0 : value;
}
// A read proved to hold the only reference to a field's array: the object's own array itself.
function __updatableInPlaceRead(object, name) {
  const o = __pdo(object);
  if (o !== null && typeof o === "object" && __holds(o, name)) {
    const v = o[name];
    return v === void 0 || v === null ? [] : Array.isArray(v) ? v : [v];
  }
  return __heldMany(o == null ? void 0 : o[name]);
}
// Overrides of a copy, each stored as a value is.
function __storedOverrides(overrides) {
  for (const k of Object.keys(overrides)) overrides[k] = __stored(overrides[k]);
  return overrides;
}
// A copy changing its source itself, when it holds the only reference to it (pure/specification/IN_PLACE_UPDATE_ANALYSIS.md):
// only an instance this program built (not a metadata element, not frozen), its kept defaults dropped — a copy computes
// its own from its own values. Any other is copied.
function __copyInPlace(base, overrides) {
  if (base === null || typeof base !== "object" || Array.isArray(base) || Object.isFrozen(base)
      || ("__purePath" in base && !base.__isCopy) || base.__isLambdaCopy) return __copy(base, overrides);
  __givenTypeChecked(base, __storedOverrides(overrides));
  __keptDefaults.delete(base);
  return Object.assign(base, overrides);
}
// Whether `base` can be written: what __copyInPlace asks before it writes. A copy written as field writes
// (translation.pure, copyStatements) asks it, then writes.
function __writable(base) {
  if (base === null || typeof base !== "object" || Array.isArray(base) || Object.isFrozen(base)
      || ("__purePath" in base && !base.__isCopy) || base.__isLambdaCopy) return false;
  __keptDefaults.delete(base);
  return true;
}
function __copyIfUpdatableInPlace(base, overrides, updatableInPlace) { return updatableInPlace ? __copyInPlace(base, overrides) : __copy(base, overrides); }
function __copyCtx(src, fill) {
  if (Array.isArray(src) && src.length === 1) src = src[0];
  const self = __markCopy(__spreadEager(src));
  const copied = { classifierGenericType: self.classifierGenericType };
  __ctorStack.push(self);
  try {
    fill(self);
  } finally {
    __ctorStack.pop();
  }
  __givenTypeChecked(copied, self);
  return __readThroughOverride(self);
}
function __genericType(v) {
  if (v === void 0 || v === null) return void 0;
  // A COLLECTION's generic type is the least common supertype of its
  // elements' types (`[1,2,3]->type()` -> Integer; mixed Integer/String ->
  // Any; CO_Address+CO_Location -> their shared CO_GeographicEntity).
  // Candidate starts at the first element's type and climbs one
  // generalization step (through the metadata globals) until every element's
  // type is a subtype of it.
  if (Array.isArray(v)) {
    if (v.length === 0) return __newCgt({ type: __pureResolve("platform::pure::metamodel::type::Nil") });
    if (v.length === 1) return __genericType(v[0]);
    const pathOf = (x) => {
      const g = __genericType(x);
      const t = g && g.type;
      return t && (t.__purePath !== void 0 ? t.__purePath : t.path);
    };
    return __newCgt({ type: __pureResolve(__commonAncestor(v.map(pathOf))) });
  }
  if (typeof v === "bigint") {
    return __newCgt({ type: __pureResolve("platform::pure::metamodel::type::primitives::Integer") });
  }
  if (v instanceof Big) {
    return __newCgt({ type: __pureResolve("platform::pure::metamodel::type::primitives::Decimal") });
  }
  if (typeof v === "number") {
    return __newCgt({ type: __pureResolve("platform::pure::metamodel::type::primitives::Float") });
  }
  if (typeof v === "string") {
    return __newCgt({ type: __pureResolve("platform::pure::metamodel::type::primitives::String") });
  }
  if (typeof v === "boolean") {
    return __newCgt({ type: __pureResolve("platform::pure::metamodel::type::primitives::Boolean") });
  }
  if (v instanceof Date) {
    return __newCgt({ type: __pureResolve("platform::pure::metamodel::type::primitives::" + (__isTime(v) ? "StrictTime" : "Date")) });
  }
  return __pdo(v).classifierGenericType;
}
const __reservedProxyProps = /* @__PURE__ */ new Set([
  "then",
  "toJSON",
  "toString",
  "valueOf",
  "asymmetricMatch",
  "constructor",
  "Symbol.toPrimitive",
  "Symbol.iterator",
  "@@toPrimitive",
  "@@iterator",
  "@@toStringTag"
]);
// A StrictTime: a Date of the first day of 1970, so that times order, printed as it is written. In Pure it is no Date.
function __ptime(lit) {
  const d = new Date("1970-01-01T" + (/:.*:/.test(lit) ? lit : lit + ":00") + "Z");
  d.__lit = lit;
  d.__fmt = lit;
  return d;
}
function __isTime(v) {
  return v instanceof Date && v.__lit !== void 0 && /^\d{1,2}:/.test(v.__lit);
}
function __pdate(lit) {
  if (/^\d{1,2}:/.test(lit)) return __ptime(lit);
  const m = /^(\d{1,6})(?:-(\d{1,2}))?(?:-(\d{1,2}))?(?:T(\d{1,2})(?::(\d{1,2})(?::(\d{1,2})(?:\.(\d+))?)?)?)?([zZ]|[+-]\d{2}:?\d{2})?$/.exec(lit);
  let parse = lit;
  if (m !== null) {
    const Y = parseInt(m[1], 10) > 9999 ? "+" + m[1].padStart(6, "0") : m[1].padStart(4, "0");
    const Mo = (m[2] || "01").padStart(2, "0"), Da = (m[3] || "01").padStart(2, "0");
    const H = (m[4] || "00").padStart(2, "0"), Mi = (m[5] || "00").padStart(2, "0"), S = (m[6] || "00").padStart(2, "0");
    const ms = m[7] ? (m[7] + "000").slice(0, 3) : "000";
    parse = Y + "-" + Mo + "-" + Da + "T" + H + ":" + Mi + ":" + S + "." + ms + (m[8] || "Z");
  }
  const d = new Date(parse);
  d.__lit = lit;
  // Out of JS Date range (year beyond ±275760, e.g. adjust-by-big-number
  // expecteds like 33803336-12-17): the getters all read NaN, so canonicalize
  // __fmt from the literal's own fields instead — the same parse+render pair
  // __adjust uses, so both sides of an equality land on identical strings.
  d.__fmt = isNaN(d.getTime())
    ? __renderLit(__parseLitToFields(lit), __parseLitToFields(lit).gran)
    : __formatPureDate(d);
  return d;
}
function __formatPureDate(d) {
  const lit = d.__lit;
  if (__isTime(d)) return lit;
  const p2 = (n) => String(n).padStart(2, "0");
  if (lit === void 0) {
    let s = d.toISOString();
    if (s.endsWith("Z")) s = s.slice(0, -1);
    if (s.endsWith(".000")) s = s.slice(0, -4);
    return s;
  }
  // An invalid-Date CARRIER (__adjust's result) holds its value only in the
  // literal, rendered canonical and in UTC; its getters are all NaN.
  if (Number.isNaN(d.getTime())) return lit.replace(/([zZ]|[+-]\d{2}:?\d{2})$/, "");
  const Y = String(d.getUTCFullYear()).padStart(4, "0");
  const Mo = p2(d.getUTCMonth() + 1), Da = p2(d.getUTCDate());
  const tIdx = lit.indexOf("T");
  if (tIdx < 0) {
    const parts = lit.split("-").length;
    return parts === 1 ? Y : parts === 2 ? Y + "-" + Mo : Y + "-" + Mo + "-" + Da;
  }
  const H = p2(d.getUTCHours()), Mi = p2(d.getUTCMinutes()), S = p2(d.getUTCSeconds());
  const timeNoTz = lit.slice(tIdx + 1).replace(/([zZ]|[+-]\d{2}:?\d{2})$/, "");
  const colons = (timeNoTz.match(/:/g) || []).length;
  const dot = /\.(\d+)/.exec(timeNoTz);
  let out = Y + "-" + Mo + "-" + Da + "T" + H;
  if (colons >= 1) out += ":" + Mi;
  if (colons >= 2) out += ":" + S;
  if (dot !== null) out += "." + dot[1];
  return out;
}
// ===== Variant (platform::pure::metamodel::variant::Variant) =====
// A Variant wraps an immutable JSON tree:
//   null | boolean | bigint (JSON integer) | number (JSON decimal) |
//   string | Array | Map (JSON object, insertion-ordered).
// bigint-vs-number keeps the JSON integer/decimal token distinction that
// to(@Integer)/to(@Float) dispatch on — JSON.parse would collapse both to
// number, so parsing is hand-rolled. Coercion rules and error messages
// mirror the Java backends (Jackson node-type names: NULL, BOOLEAN, NUMBER,
// STRING, ARRAY, OBJECT) — they are part of the cross-platform PCT contract.
const __VARIANT_PATH = "platform::pure::metamodel::variant::Variant";
const __VARIANT_P = "platform::pure::metamodel::type::primitives::";
function __mkVariant(tree) {
  // classifierGenericType makes __matchType/cast/instanceOf see a Variant
  return { __variantJson: tree, classifierGenericType: __newCgt({ type: __pureResolve(__VARIANT_PATH) }) };
}
function __vScalar(v) {
  return Array.isArray(v) ? (v.length === 0 ? null : v[0]) : v === void 0 ? null : v;
}
function __fromJson(s) {
  return __mkVariant(__variantParse(String(__vScalar(s))));
}
function __variantToJson(v) {
  return __variantJsonStr(__vScalar(v).__variantJson);
}
function __variantParse(text) {
  let pos = 0;
  const ws = () => {
    while (pos < text.length && " \t\n\r".includes(text[pos])) pos++;
  };
  const err = (m) => {
    throw new Error("Invalid JSON (at offset " + pos + "): " + m);
  };
  const notEnded = () => {
    if (pos >= text.length) err("Unexpected end of input");
  };
  const str = () => {
    if (text[pos] !== '"') err("Expected '\"'");
    let out = "";
    pos++;
    for (;;) {
      if (pos >= text.length) err("Unterminated string");
      const c = text[pos++];
      if (c === '"') return out;
      if (c !== "\\") {
        out += c;
        continue;
      }
      if (pos >= text.length) err("Unterminated escape");
      const e = text[pos++];
      if (e === '"') out += '"';
      else if (e === "\\") out += "\\";
      else if (e === "/") out += "/";
      else if (e === "b") out += "\b";
      else if (e === "f") out += "\f";
      else if (e === "n") out += "\n";
      else if (e === "r") out += "\r";
      else if (e === "t") out += "\t";
      else if (e === "u") {
        if (!/^[0-9a-fA-F]{4}$/.test(text.slice(pos, pos + 4))) err("Invalid unicode escape");
        out += String.fromCharCode(parseInt(text.slice(pos, pos + 4), 16));
        pos += 4;
      } else err("Invalid escape character '\\" + e + "'");
    }
  };
  const num = () => {
    const start = pos;
    if (text[pos] === "-") pos++;
    while (pos < text.length && text[pos] >= "0" && text[pos] <= "9") pos++;
    let integral = true;
    if (text[pos] === ".") {
      integral = false;
      pos++;
      while (pos < text.length && text[pos] >= "0" && text[pos] <= "9") pos++;
    }
    if (text[pos] === "e" || text[pos] === "E") {
      integral = false;
      pos++;
      if (text[pos] === "+" || text[pos] === "-") pos++;
      while (pos < text.length && text[pos] >= "0" && text[pos] <= "9") pos++;
    }
    const lit = text.slice(start, pos);
    if (lit === "" || lit === "-") err("Unexpected token");
    return integral ? BigInt(lit) : Number(lit);
  };
  const obj = () => {
    pos++;
    const m = new Map();
    ws();
    notEnded();
    if (text[pos] === "}") {
      pos++;
      return m;
    }
    for (;;) {
      ws();
      const k = str();
      ws();
      if (text[pos] !== ":") err("Expected ':'");
      pos++;
      ws();
      m.set(k, value());
      ws();
      notEnded();
      if (text[pos] === ",") {
        pos++;
        continue;
      }
      if (text[pos] === "}") {
        pos++;
        return m;
      }
      err("Expected ',' or '}'");
    }
  };
  const arr = () => {
    pos++;
    const a = [];
    ws();
    notEnded();
    if (text[pos] === "]") {
      pos++;
      return a;
    }
    for (;;) {
      ws();
      a.push(value());
      ws();
      notEnded();
      if (text[pos] === ",") {
        pos++;
        continue;
      }
      if (text[pos] === "]") {
        pos++;
        return a;
      }
      err("Expected ',' or ']'");
    }
  };
  const value = () => {
    notEnded();
    const c = text[pos];
    if (c === "{") return obj();
    if (c === "[") return arr();
    if (c === '"') return str();
    if (text.startsWith("true", pos)) {
      pos += 4;
      return true;
    }
    if (text.startsWith("false", pos)) {
      pos += 5;
      return false;
    }
    if (text.startsWith("null", pos)) {
      pos += 4;
      return null;
    }
    return num();
  };
  ws();
  const v = value();
  ws();
  if (pos < text.length) err("Unexpected trailing content");
  return v;
}
function __variantJsonStr(t) {
  if (t === null) return "null";
  if (typeof t === "boolean" || typeof t === "bigint") return String(t);
  // Whole decimals keep a .0 suffix, matching Java's Double.toString
  if (typeof t === "number") return Number.isInteger(t) ? t.toFixed(1) : String(t);
  if (typeof t === "string") return JSON.stringify(t);
  if (Array.isArray(t)) return "[" + t.map(__variantJsonStr).join(",") + "]";
  let out = "{";
  let first = true;
  for (const [k, v] of t) {
    if (!first) out += ",";
    first = false;
    out += JSON.stringify(k) + ":" + __variantJsonStr(v);
  }
  return out + "}";
}
function __variantNodeType(t) {
  if (t === null) return "NULL";
  if (typeof t === "boolean") return "BOOLEAN";
  if (typeof t === "bigint" || typeof t === "number") return "NUMBER";
  if (typeof t === "string") return "STRING";
  return Array.isArray(t) ? "ARRAY" : "OBJECT";
}
function __toVariant(vals) {
  if (Array.isArray(vals)) {
    if (vals.length === 0) return __mkVariant(null);
    if (vals.length === 1) return __mkVariant(__variantValueTree(vals[0]));
    return __mkVariant(vals.map(__variantValueTree));
  }
  return __mkVariant(__variantValueTree(vals));
}
function __variantValueTree(v) {
  if (v === void 0 || v === null) return null;
  if (Array.isArray(v)) return v.map(__variantValueTree);
  if (typeof v === "bigint" || typeof v === "number" || typeof v === "boolean" || typeof v === "string") return v;
  if (v instanceof Big) return Number(v.toString());
  if (v instanceof Date) return __formatPureDate(v);
  if (typeof v === "object") {
    if (v.__variantJson !== void 0) return v.__variantJson;
    if (__isMap(v)) {
      // Object keys are rendered in sorted order for deterministic output
      const entries = v.__mapEntries.map(([k, val]) => {
        if (typeof k !== "string") throw new Error("Only maps with String keys can be converted to Variant, got key: " + __toString(k));
        return [k, __variantValueTree(val)];
      });
      entries.sort((x, y) => (x[0] < y[0] ? -1 : x[0] > y[0] ? 1 : 0));
      return new Map(entries);
    }
    if (v.values !== void 0) return __asArr(v.values).map(__variantValueTree); // List instance
  }
  throw new Error(__toString(v) + " - not supported!");
}
function __vDescName(d) {
  const simple = (path) =>
    path && (path.startsWith("platform::pure::metamodel::") || path.startsWith("platform::pure::functions::"))
      ? path.split("::").pop()
      : path || "?";
  return simple(d.p) + (d.a.length ? "<" + d.a.map(__vDescName).join(", ") + ">" : "");
}
function __variantTo(v, d) {
  // d: {p: '<type path>', a: [...]} — target-type descriptor built by the
  // translator from the @T holder at translation time
  const x = __vScalar(v);
  if (x === null) return [];
  const r = __variantCoerce(x.__variantJson, d);
  return r === null ? [] : r;
}
// The same descriptor, of the type a held `@T` names.
function __variantTargetOf(holder) {
  return __variantDescriptor(__asArr(__vScalar(__asArr(holder)[0]?.genericType)?.typeArguments)[0]);
}
function __variantDescriptor(genericType) {
  return { p: __typePath(genericType?.type) || "?", a: __asArr(genericType?.typeArguments).map(__variantDescriptor) };
}
function __variantToMany(v, d) {
  const x = __vScalar(v);
  if (x === null) return [];
  const t = x.__variantJson;
  if (!Array.isArray(t)) throw new Error("Expect variant that contains an 'ARRAY', but got '" + __variantNodeType(t) + "'");
  return t.map((e) => __variantCoerce(e, d)).filter((e) => e !== null);
}
function __variantGet(v, k) {
  // get(Variant[0..1], String[1]) / get(Variant[0..1], Integer[1]) — mirrors
  // the pure-level definition (to(@Map<String, Variant>) / toMany(@Variant)->at)
  const x = __vScalar(v);
  if (x === null) return [];
  const t = x.__variantJson;
  if (typeof k === "bigint") {
    if (!Array.isArray(t)) throw new Error("Expect variant that contains an 'ARRAY', but got '" + __variantNodeType(t) + "'");
    const i = Number(k);
    if (i < 0 || i >= t.length) throw new Error("The system is trying to get an element at offset " + i + " where the collection is of size " + t.length);
    return [__mkVariant(t[i])];
  }
  if (t === null) return [];
  if (!(t instanceof Map)) throw new Error("Variant of type '" + __variantNodeType(t) + "' cannot be converted to Map<String, Variant>");
  return t.has(k) ? [__mkVariant(t.get(k))] : [];
}
function __variantCoerce(t, d) {
  if (d.p === __VARIANT_PATH) return __mkVariant(t);
  if (t === null) return null;
  let wrong = false;
  if (d.p === "platform::pure::functions::collection::List") {
    if (Array.isArray(t)) {
      const ed = d.a[0] || { p: void 0, a: [] };
      return __newOf("platform$pure$functions$collection$List", {
        values: t.map((e) => __variantCoerce(e, ed)).filter((e) => e !== null),
        // self-describing tag so the JS->Truffle marshaller lifts to a List PDO
        classifierGenericType: __newCgt({ type: __pureResolve("platform::pure::functions::collection::List") })
      });
    }
    wrong = true;
  } else if (d.p === "platform::pure::functions::collection::Map" && d.a[0] && d.a[0].p === __VARIANT_P + "String") {
    if (t instanceof Map) {
      const vd = d.a[1] || { p: void 0, a: [] };
      const entries = [];
      for (const [k, v] of t) {
        const c = __variantCoerce(v, vd);
        entries.push([k, c === null ? [] : c]);
      }
      return __pmWithEntries(__PM_EMPTY, entries);
    }
    wrong = true;
  } else if (d.p === __VARIANT_P + "Integer") {
    if (typeof t === "bigint" || typeof t === "string") return __parseInteger(String(t));
    wrong = true;
  } else if (d.p === __VARIANT_P + "Float") {
    if (typeof t === "bigint") return Number(t);
    if (typeof t === "number") return t;
    if (typeof t === "string") {
      const n = Number(t);
      if (Number.isNaN(n)) throw new Error('For input string: "' + t + '"');
      return n;
    }
    wrong = true;
  } else if (d.p === __VARIANT_P + "StrictDate") {
    if (typeof t === "string") {
      if (!/^\d{4}-\d{1,2}-\d{1,2}$/.test(t)) throw new Error("StrictDate must be a calendar day, got: " + t);
      return __pdate(t);
    }
    wrong = true;
  } else if (d.p === __VARIANT_P + "DateTime") {
    if (typeof t === "string") {
      if (!t.includes("T")) throw new Error("DateTime must include time information, got: " + t);
      return __pdate(t);
    }
    wrong = true;
  } else if (d.p === __VARIANT_P + "String") {
    if (typeof t === "string") return t;
    if (typeof t === "bigint") return String(t);
    if (typeof t === "number") return Number.isInteger(t) ? t.toFixed(1) : String(t);
    if (typeof t === "boolean") return String(t);
    wrong = true;
  } else if (d.p === __VARIANT_P + "Boolean") {
    if (typeof t === "boolean") return t;
    if (typeof t === "string") {
      if (t === "true") return true;
      if (t === "false") return false;
      throw new Error("Invalid Pure Boolean: '" + t + "'");
    }
    wrong = true;
  }
  if (wrong) throw new Error("Variant of type '" + __variantNodeType(t) + "' cannot be converted to " + __vDescName(d));
  throw new Error(__vDescName(d) + " is not managed yet!");
}
function __toString(v) {
  if (v === void 0 || v === null) return "";
  // A Float is a JS number (an Integer is a bigint): always a decimal point, never an exponent — whatever the
  // argument's declared type (a Number-typed `n` holding 17.0 is '17.0').
  if (typeof v === "number") return __floatStr1(v);
  if (v instanceof Big) return v.toString();
  if (v instanceof Date) return __formatPureDate(v);
  if (Array.isArray(v)) return "[" + v.map(__toString).join(", ") + "]";
  if (typeof v === "object") {
    if (v.__variantJson !== void 0) return __variantJsonStr(v.__variantJson);
    if (typeof v.__purePath === "string") {
      const nm = Array.isArray(v.name) ? v.name[0] : v.name;
      if (typeof nm === "string" && nm.length) return nm;
      return v.__purePath.split("::").pop();
    }
    if (v.first !== void 0 && v.second !== void 0)
      return "<" + __toString(v.first) + ", " + __toString(v.second) + ">";
    if (Array.isArray(v.values))
      return "[" + v.values.map(__toString).join(", ") + "]";
    if (typeof v.name === "string") return v.name;
    return __json(v);
  }
  return String(v);
}
function __pureFormat(v, depth) {
  if (v === void 0 || v === null) return "";
  if (Array.isArray(v)) {
    if (v.length === 0) return "";
    return v.map((e) => __pureFormat(e, depth)).join("\n");
  }
  if (typeof v === "string") return depth === 0 ? v : "'" + v + "'";
  if (typeof v === "bigint") return v.toString();
  if (typeof v === "number" || typeof v === "boolean") return String(v);
  if (v instanceof Big) return v.toString();
  if (v instanceof Date) return __formatPureDate(v);
  if (typeof v === "object") {
    if (v.__variantJson !== void 0) return __variantJsonStr(v.__variantJson);
    const cgt = v.classifierGenericType;
    if (cgt && cgt.type) {
      const typePath = cgt.type.__purePath || cgt.type.path || "";
      const className = typePath.split("::").pop() || "Object";
      const childIndent = "  ".repeat(depth + 1);
      const keys = Object.keys(__whole(v)).filter((k) => !k.startsWith("_") && k !== "classifierGenericType" && v[k] !== void 0);
      let out = className;
      for (const k of keys) {
        const valFmt = __pureFormat(v[k], depth + 1);
        out += "\n" + childIndent + k + ": " + valFmt;
      }
      return out;
    }
    return __toString(v);
  }
  return String(v);
}
// platform::pure::functions::io::withSilencedPrint — suppress the WRITE only. The
// native's contract is that `println(x)` still RETURNS 'x\n'; just nothing
// reaches stdout. Nesting is counted so an inner silence cannot un-silence an
// outer one, and the counter is restored on throw.
let __printSilenceDepth = 0;
function __withSilencedPrint(body) {
  __printSilenceDepth++;
  try { return typeof body === "function" ? body() : body; }
  finally { __printSilenceDepth--; }
}
// The WRITE for print/println. process.stdout.write, not console.log: console.log
// appends a newline of its own, which made `print` behave like `println` and
// `println` emit TWO. That broke the ANSI progress display outright — it redraws
// the bar in place with cursor-up/down, so a stray newline after every write
// pushed the cursor off the bar line and each redraw landed on a fresh line,
// leaving a stale bar frozen at its first value while the run advanced.
// Return values are unchanged: println still RETURNS 'x\n'.
function __writeOut(s) {
  if (__printSilenceDepth !== 0) return;
  if (typeof process !== "undefined" && process.stdout && process.stdout.write) {
    process.stdout.write(s);
  } else {
    // No stdout (a browser, say): console.log is the only sink, newline and all.
    console.log(s);
  }
}
function __print(v) {
  const s = __pureFormat(v, 0);
  __writeOut(s);
  return s;
}
function __println(v) {
  const s = __pureFormat(v, 0) + "\n";
  __writeOut(s);
  return s;
}
