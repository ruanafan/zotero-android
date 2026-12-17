/*
 * Zotero Android: polyfills for older Android System WebView versions.
 *
 * The reader's pdf.js (5.x, modern build) and its view code call recent JavaScript built-ins without
 * fallbacks. On a WebView older than Chromium 119, Promise.withResolvers is missing and the PDF view
 * never initializes, so the reader never opens the document. ReaderViewModel prepends this file to
 * the reader's view.js, pdf.mjs and pdf.worker.mjs (main page, PDF viewer frame and pdf.js worker).
 *
 * Only defines what is missing; it changes nothing on an up-to-date WebView.
 */
(function () {
  "use strict";
  var g = typeof globalThis !== "undefined" ? globalThis : typeof self !== "undefined" ? self : this;

  function define(target, name, value) {
    if (target && typeof target[name] === "undefined") {
      Object.defineProperty(target, name, { value: value, writable: true, configurable: true, enumerable: false });
    }
  }

  // Chromium 119
  define(Promise, "withResolvers", function () {
    var resolve, reject;
    var promise = new this(function (res, rej) {
      resolve = res;
      reject = rej;
    });
    return { promise: promise, resolve: resolve, reject: reject };
  });

  // Chromium 128
  define(Promise, "try", function (callback) {
    var args = Array.prototype.slice.call(arguments, 1);
    return new this(function (resolve) {
      resolve(callback.apply(undefined, args));
    });
  });

  // Not in Chromium yet. Neumaier summation, close to the exact result of the spec.
  define(Math, "sumPrecise", function (items) {
    var sum = 0;
    var compensation = 0;
    var count = 0;
    for (var it = items[Symbol.iterator](), step = it.next(); !step.done; step = it.next()) {
      var value = step.value;
      if (typeof value !== "number") {
        throw new TypeError("Math.sumPrecise requires numbers");
      }
      count++;
      var t = sum + value;
      if (Math.abs(sum) >= Math.abs(value)) {
        compensation += (sum - t) + value;
      } else {
        compensation += (value - t) + sum;
      }
      sum = t;
    }
    return count === 0 ? -0 : sum + compensation;
  });

  // Chromium 136
  define(RegExp, "escape", function (string) {
    return String(string).replace(/[\\^$.*+?()[\]{}|\/]/g, "\\$&")
      .replace(/^[0-9a-zA-Z]/, function (c) {
        return "\\x" + c.charCodeAt(0).toString(16).padStart(2, "0");
      });
  });

  // Chromium 114. Copies instead of detaching, which callers can't tell apart unless they reuse
  // the old buffer, which detaching is meant to prevent anyway.
  function transfer(newLength) {
    var length = newLength === undefined ? this.byteLength : newLength;
    var copy = new ArrayBuffer(length);
    new Uint8Array(copy).set(new Uint8Array(this, 0, Math.min(length, this.byteLength)));
    return copy;
  }
  define(ArrayBuffer.prototype, "transfer", transfer);
  define(ArrayBuffer.prototype, "transferToFixedLength", transfer);

  // Chromium 117
  define(Object, "groupBy", function (items, callback) {
    var result = Object.create(null);
    var index = 0;
    for (var it = items[Symbol.iterator](), step = it.next(); !step.done; step = it.next()) {
      var key = callback(step.value, index++);
      (result[key] || (result[key] = [])).push(step.value);
    }
    return result;
  });
  define(Map, "groupBy", function (items, callback) {
    var result = new Map();
    var index = 0;
    for (var it = items[Symbol.iterator](), step = it.next(); !step.done; step = it.next()) {
      var key = callback(step.value, index++);
      if (!result.has(key)) {
        result.set(key, []);
      }
      result.get(key).push(step.value);
    }
    return result;
  });

  // Chromium 121
  define(Array, "fromAsync", async function (items, mapFn, thisArg) {
    var result = [];
    var index = 0;
    if (items[Symbol.asyncIterator]) {
      for await (var value of items) {
        result.push(mapFn ? await mapFn.call(thisArg, value, index++) : value);
      }
    } else {
      for (var value2 of items) {
        var awaited = await value2;
        result.push(mapFn ? await mapFn.call(thisArg, awaited, index++) : awaited);
      }
    }
    return result;
  });

  // Chromium 97, 110
  [Array.prototype, Object.getPrototypeOf(Int8Array.prototype)].forEach(function (proto) {
    define(proto, "findLast", function (predicate, thisArg) {
      for (var i = this.length - 1; i >= 0; i--) {
        if (predicate.call(thisArg, this[i], i, this)) return this[i];
      }
      return undefined;
    });
    define(proto, "findLastIndex", function (predicate, thisArg) {
      for (var i = this.length - 1; i >= 0; i--) {
        if (predicate.call(thisArg, this[i], i, this)) return i;
      }
      return -1;
    });
    define(proto, "toReversed", function () {
      return this.slice().reverse();
    });
    define(proto, "toSorted", function (compareFn) {
      return this.slice().sort(compareFn);
    });
    define(proto, "with", function (index, value) {
      var copy = this.slice();
      copy[index < 0 ? this.length + index : index] = value;
      return copy;
    });
  });
  define(Array.prototype, "toSpliced", function () {
    var copy = this.slice();
    copy.splice.apply(copy, arguments);
    return copy;
  });

  // Chromium 122
  var setMethods = {
    union: function (other) {
      var result = new Set(this);
      other.keys && iterate(other.keys(), function (v) { result.add(v); });
      return result;
    },
    intersection: function (other) {
      var result = new Set();
      this.forEach(function (v) { if (other.has(v)) result.add(v); });
      return result;
    },
    difference: function (other) {
      var result = new Set();
      this.forEach(function (v) { if (!other.has(v)) result.add(v); });
      return result;
    },
    symmetricDifference: function (other) {
      var result = new Set(this);
      var self = this;
      iterate(other.keys(), function (v) {
        if (self.has(v)) result.delete(v); else result.add(v);
      });
      return result;
    },
    isSubsetOf: function (other) {
      var ok = true;
      this.forEach(function (v) { if (!other.has(v)) ok = false; });
      return ok;
    },
    isSupersetOf: function (other) {
      var self = this;
      var ok = true;
      iterate(other.keys(), function (v) { if (!self.has(v)) ok = false; });
      return ok;
    },
    isDisjointFrom: function (other) {
      var ok = true;
      this.forEach(function (v) { if (other.has(v)) ok = false; });
      return ok;
    },
  };
  function iterate(iterator, fn) {
    for (var step = iterator.next(); !step.done; step = iterator.next()) fn(step.value);
  }
  Object.keys(setMethods).forEach(function (name) {
    define(Set.prototype, name, setMethods[name]);
  });

  // Proposal, used by pdf.js (it polyfills getOrInsertComputed on Map only)
  [Map.prototype, WeakMap.prototype].forEach(function (proto) {
    define(proto, "getOrInsert", function (key, value) {
      if (!this.has(key)) this.set(key, value);
      return this.get(key);
    });
    define(proto, "getOrInsertComputed", function (key, callback) {
      if (!this.has(key)) this.set(key, callback(key));
      return this.get(key);
    });
  });

  // Chromium 140
  var BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
  define(Uint8Array.prototype, "toBase64", function (options) {
    var alphabet = options && options.alphabet === "base64url"
      ? BASE64.slice(0, 62) + "-_" : BASE64;
    var omitPadding = !!(options && options.omitPadding);
    var out = "";
    for (var i = 0; i < this.length; i += 3) {
      var a = this[i], b = this[i + 1], c = this[i + 2];
      out += alphabet[a >> 2] + alphabet[((a & 3) << 4) | ((b || 0) >> 4)];
      out += i + 1 < this.length ? alphabet[((b & 15) << 2) | ((c || 0) >> 6)] : (omitPadding ? "" : "=");
      out += i + 2 < this.length ? alphabet[c & 63] : (omitPadding ? "" : "=");
    }
    return out;
  });
  define(Uint8Array, "fromBase64", function (string, options) {
    var s = String(string).replace(/[\t\n\f\r ]/g, "");
    if (options && options.alphabet === "base64url") {
      s = s.replace(/-/g, "+").replace(/_/g, "/");
    }
    var binary = atob(s.padEnd(Math.ceil(s.length / 4) * 4, "="));
    var bytes = new Uint8Array(binary.length);
    for (var i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
    return bytes;
  });
  define(Uint8Array.prototype, "toHex", function () {
    var out = "";
    for (var i = 0; i < this.length; i++) out += (this[i] < 16 ? "0" : "") + this[i].toString(16);
    return out;
  });
  define(Uint8Array, "fromHex", function (string) {
    var s = String(string);
    if (s.length % 2 !== 0 || /[^0-9a-fA-F]/.test(s)) {
      throw new SyntaxError("Invalid hex string");
    }
    var bytes = new Uint8Array(s.length / 2);
    for (var i = 0; i < bytes.length; i++) bytes[i] = parseInt(s.substr(i * 2, 2), 16);
    return bytes;
  });

  // Chromium 122: iterator helpers, on the shared iterator prototype
  var IteratorPrototype = Object.getPrototypeOf(Object.getPrototypeOf([][Symbol.iterator]()));
  function helper(name, make) {
    define(IteratorPrototype, name, make);
  }
  function wrap(nextFn) {
    var it = Object.create(IteratorPrototype);
    it.next = nextFn;
    it[Symbol.iterator] = function () { return this; };
    return it;
  }
  helper("map", function (fn) {
    var src = this, i = 0;
    return wrap(function () {
      var s = src.next();
      return s.done ? s : { value: fn(s.value, i++), done: false };
    });
  });
  helper("filter", function (fn) {
    var src = this, i = 0;
    return wrap(function () {
      for (var s = src.next(); !s.done; s = src.next()) {
        if (fn(s.value, i++)) return { value: s.value, done: false };
      }
      return { value: undefined, done: true };
    });
  });
  helper("take", function (limit) {
    var src = this, left = limit;
    return wrap(function () {
      if (left-- <= 0) return { value: undefined, done: true };
      return src.next();
    });
  });
  helper("drop", function (count) {
    var src = this, toSkip = count;
    return wrap(function () {
      while (toSkip > 0) { toSkip--; if (src.next().done) return { value: undefined, done: true }; }
      return src.next();
    });
  });
  helper("flatMap", function (fn) {
    var src = this, inner = null, i = 0;
    return wrap(function () {
      for (;;) {
        if (inner) {
          var r = inner.next();
          if (!r.done) return r;
          inner = null;
        }
        var s = src.next();
        if (s.done) return s;
        inner = fn(s.value, i++)[Symbol.iterator]();
      }
    });
  });
  helper("toArray", function () {
    var out = [];
    iterate(this, function (v) { out.push(v); });
    return out;
  });
  helper("forEach", function (fn) {
    var i = 0;
    iterate(this, function (v) { fn(v, i++); });
  });
  helper("reduce", function (fn, initial) {
    var i = 0, acc = initial, first = arguments.length < 2;
    iterate(this, function (v) {
      if (first) { acc = v; first = false; } else { acc = fn(acc, v, i); }
      i++;
    });
    return acc;
  });
  helper("some", function (fn) {
    var i = 0;
    for (var s = this.next(); !s.done; s = this.next()) if (fn(s.value, i++)) return true;
    return false;
  });
  helper("every", function (fn) {
    var i = 0;
    for (var s = this.next(); !s.done; s = this.next()) if (!fn(s.value, i++)) return false;
    return true;
  });
  helper("find", function (fn) {
    var i = 0;
    for (var s = this.next(); !s.done; s = this.next()) if (fn(s.value, i++)) return s.value;
    return undefined;
  });

  // Chromium 124
  if (typeof AbortSignal !== "undefined") {
    define(AbortSignal, "any", function (signals) {
      var controller = new AbortController();
      signals.forEach(function (signal) {
        if (signal.aborted) controller.abort(signal.reason);
        else signal.addEventListener("abort", function () { controller.abort(signal.reason); }, { once: true });
      });
      return controller.signal;
    });
  }
  if (typeof ReadableStream !== "undefined") {
    define(ReadableStream.prototype, Symbol.asyncIterator, async function* () {
      var reader = this.getReader();
      try {
        for (;;) {
          var r = await reader.read();
          if (r.done) return;
          yield r.value;
        }
      } finally {
        reader.releaseLock();
      }
    });
  }
})();
