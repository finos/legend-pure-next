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

// Synchronous raw-DEFLATE (RFC 1951) decompressor — zero deps, identical in Node
// and the browser. The PDB reader needs a SYNCHRONOUS inflate: the translated
// runtime calls __metadataRead synchronously, so the browser's async
// DecompressionStream can't back it. Inflation is lazy (only entries actually
// read get inflated), so compiling a small file touches only a handful of blobs.
//
// A symbol is found by looking up the next FAST_BITS bits in a table, which gives it with the number of bits it takes.
// The few symbols whose code is longer are found a bit at a time (the classic "tinf" way, Joergen Ibsen, zlib-license).
// Compressed bytes that are cut or wrong are an error.

const LENGTH_BASE = [3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258];
const LENGTH_BITS = [0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0];
const DIST_BASE = [1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577];
const DIST_BITS = [0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13];
// Order in which the 19 code-length-code lengths appear in a dynamic block.
const CLC_ORDER = [16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15];


// What a table says of a code, in one number: how many bits the code takes (bits 0-3), how many follow it (bits 4-7),
// what it is (bits 8-9), and its value (from bit 16): a byte, or the smallest length or distance it stands for.
// 0: a code longer than FAST_BITS, or none.
const FAST_BITS = 9;
const FAST_SIZE = 1 << FAST_BITS;
const LITERAL = 1 << 8, REPEAT = 2 << 8, END = 3 << 8, KIND = 3 << 8;
const literalOf = (value) => (value << 16) | LITERAL;
const repeatOf = (base, extra) => (base << 16) | REPEAT | (extra << 4);

const LITERAL_OR_LENGTH = Int32Array.from({ length: 288 }, (_, s) =>
    s < 256 ? literalOf(s) : s === 256 ? END : s < 286 ? repeatOf(LENGTH_BASE[s - 257], LENGTH_BITS[s - 257]) : 0);
const DISTANCE = Int32Array.from({ length: 32 }, (_, s) => s < 30 ? repeatOf(DIST_BASE[s], DIST_BITS[s]) : 0);
const CODE_LENGTH = Int32Array.from({ length: 19 }, (_, s) => literalOf(s));

// A code is written from its highest bit, and the bits are read from the lowest.
const REVERSED = Uint16Array.from({ length: FAST_SIZE }, (_, i) =>
    Array.from({ length: FAST_BITS }, (_, b) => ((i >> b) & 1) << (FAST_BITS - 1 - b)).reduce((x, y) => x | y));

const invalid = (why) => new Error(`invalid DEFLATE data: ${why}`);

// The canonical Huffman codes of an alphabet: how many there are of each length, the symbols by length, and the table.
function newTree(alphabet) {
    return { alphabet, counts: new Uint16Array(16), symbols: new Uint16Array(alphabet.length), fast: new Int32Array(FAST_SIZE) };
}

const offsets = new Uint16Array(16);
// Fill `tree` from a slice of code lengths, one for each symbol.
function buildTree(tree, lengths, off, num) {
    const { alphabet, counts, symbols, fast } = tree;
    counts.fill(0);
    for (let i = 0; i < num; i++) counts[lengths[off + i]]++;
    counts[0] = 0;
    let sum = 0, free = 1;
    for (let i = 1; i < 16; i++) {
        offsets[i] = sum;
        sum += counts[i];
        free = 2 * free - counts[i];
        if (free < 0) throw invalid("more codes than there can be");
    }
    for (let i = 0; i < num; i++) {
        const length = lengths[off + i];
        if (length !== 0) symbols[offsets[length]++] = i;
    }
    fast.fill(0);
    for (let length = 1, code = 0, at = 0; length <= FAST_BITS; length++, code <<= 1) {
        for (let n = counts[length]; n > 0; n--, code++) {
            const said = alphabet[symbols[at++]];
            if (said === 0) continue;
            for (let i = REVERSED[code] >> (FAST_BITS - length); i < FAST_SIZE; i += 1 << length) fast[i] = said | length;
        }
    }
}

const fixedLt = newTree(LITERAL_OR_LENGTH);
const fixedDt = newTree(DISTANCE);
buildTree(fixedLt, Uint8Array.from({ length: 288 }, (_, i) => i < 144 ? 8 : i < 256 ? 9 : i < 280 ? 7 : 8), 0, 288);
buildTree(fixedDt, new Uint8Array(32).fill(5), 0, 32);

// What is read (`hold`: the `bits` next bits, read ahead of what is used) and what is written.
// At most 31 bits are held, so `hold` is never negative: `>>` keeps it an integer for the engine, where `>>>` gives a
// number that may not be one, and costs a third more time.
class Inflater {
    constructor(src, size) {
        this.src = src;
        this.pos = 0;
        this.hold = 0;
        this.bits = 0;
        this.buf = new Uint8Array(size);
        this.len = 0;
    }

    // Hold at least 24 bits. Up to 4 bytes of zeros may be read past the end, as nothing says yet they are needed.
    fill() {
        while (this.bits < 24) {
            if (this.pos >= this.src.length + 4) throw invalid("it is cut");
            this.hold |= (this.pos < this.src.length ? this.src[this.pos] : 0) << this.bits;
            this.pos++;
            this.bits += 8;
        }
    }

    // The next `count` bits (16 at most), as a number.
    take(count) {
        if (this.bits < count) this.fill();
        const value = this.hold & ((1 << count) - 1);
        this.hold >>= count;
        this.bits -= count;
        return value;
    }

    // What the alphabet of `tree` says of the next code, which is not in its table.
    long(tree) {
        this.fill();
        let sum = 0, cur = 0;
        for (let length = 1; length < 16; length++) {
            cur = 2 * cur + ((this.hold >>> (length - 1)) & 1);
            sum += tree.counts[length];
            cur -= tree.counts[length];
            if (cur < 0) {
                const said = tree.alphabet[tree.symbols[sum + cur]];
                if (said === 0) break;
                return said | length;
            }
        }
        throw invalid("no such code");
    }

    // Room for `extra` more bytes.
    room(extra) {
        if (this.len + extra <= this.buf.length) return;
        const next = new Uint8Array(Math.max(2 * this.buf.length, this.len + extra, 256));
        next.set(this.buf.subarray(0, this.len));
        this.buf = next;
    }

    // The fields are kept in variables here: this is where the time goes.
    block(lt, dt) {
        const src = this.src, safe = src.length - 1, literals = lt.fast, distances = dt.fast;
        const mask = FAST_SIZE - 1;
        let { pos, hold, bits, buf, len } = this;
        for (;;) {
            if (bits < 15) {
                if (pos < safe) { hold |= (src[pos] | (src[pos + 1] << 8)) << bits; pos += 2; bits += 16; }
                else { this.pos = pos; this.hold = hold; this.bits = bits; this.fill(); pos = this.pos; hold = this.hold; bits = this.bits; }
            }
            let said = literals[hold & mask];
            if (said === 0) { this.pos = pos; this.hold = hold; this.bits = bits; said = this.long(lt); pos = this.pos; hold = this.hold; bits = this.bits; }
            hold >>= said & 15;
            bits -= said & 15;
            if ((said & KIND) === LITERAL) {
                if (len === buf.length) { this.len = len; this.room(1); buf = this.buf; }
                buf[len++] = said >> 16;
                continue;
            }
            if ((said & KIND) === END) break;

            let extra = (said >> 4) & 15;
            if (bits < 15) {
                if (pos < safe) { hold |= (src[pos] | (src[pos + 1] << 8)) << bits; pos += 2; bits += 16; }
                else { this.pos = pos; this.hold = hold; this.bits = bits; this.fill(); pos = this.pos; hold = this.hold; bits = this.bits; }
            }
            const length = (said >> 16) + (hold & ((1 << extra) - 1));
            hold >>= extra;
            bits -= extra;

            if (bits < 15) {
                if (pos < safe) { hold |= (src[pos] | (src[pos + 1] << 8)) << bits; pos += 2; bits += 16; }
                else { this.pos = pos; this.hold = hold; this.bits = bits; this.fill(); pos = this.pos; hold = this.hold; bits = this.bits; }
            }
            said = distances[hold & mask];
            if (said === 0) { this.pos = pos; this.hold = hold; this.bits = bits; said = this.long(dt); pos = this.pos; hold = this.hold; bits = this.bits; }
            hold >>= said & 15;
            bits -= said & 15;
            extra = (said >> 4) & 15;
            if (bits < extra) {
                if (pos < safe) { hold |= (src[pos] | (src[pos + 1] << 8)) << bits; pos += 2; bits += 16; }
                else { this.pos = pos; this.hold = hold; this.bits = bits; this.fill(); pos = this.pos; hold = this.hold; bits = this.bits; }
            }
            const distance = (said >> 16) + (hold & ((1 << extra) - 1));
            hold >>= extra;
            bits -= extra;

            if (distance > len) throw invalid("it repeats what is before its start");
            if (len + length > buf.length) { this.len = len; this.room(length); buf = this.buf; }
            for (let from = len - distance, end = len + length; len < end;) buf[len++] = buf[from++];
        }
        this.pos = pos;
        this.hold = hold;
        this.bits = bits;
        this.len = len;
    }

    // Bytes as they are, from the next whole byte: their number, that number again with its bits flipped, and them.
    stored() {
        this.take(this.bits & 7);
        const length = this.take(16);
        if ((this.take(16) ^ length) !== 0xffff) throw invalid("the size of a stored block is wrong");
        const from = this.pos - (this.bits >> 3);
        if (from + length > this.src.length) throw invalid("it is cut");
        this.room(length);
        this.buf.set(this.src.subarray(from, from + length), this.len);
        this.len += length;
        this.pos = from + length;
        this.hold = 0;
        this.bits = 0;
    }

    // A block that starts with its own codes, their lengths compressed too.
    dynamic() {
        const hlit = this.take(5) + 257;
        const hdist = this.take(5) + 1;
        const hclen = this.take(4) + 4;
        if (hlit > 286) throw invalid("more codes than there can be");
        codeLengths.fill(0, 0, 19);
        for (let i = 0; i < hclen; i++) codeLengths[CLC_ORDER[i]] = this.take(3);
        buildTree(clcTree, codeLengths, 0, 19);

        const total = hlit + hdist;
        for (let num = 0; num < total;) {
            this.fill();
            // these codes take 7 bits at most, so the table has them all
            const said = clcTree.fast[this.hold & (FAST_SIZE - 1)];
            if (said === 0) throw invalid("no such code");
            this.take(said & 15);
            const symbol = said >> 16;
            if (symbol < 16) { codeLengths[num++] = symbol; continue; }
            if (symbol === 16 && num === 0) throw invalid("it repeats what is before its start");
            const repeated = symbol === 16 ? codeLengths[num - 1] : 0;
            const times = symbol === 16 ? this.take(2) + 3 : symbol === 17 ? this.take(3) + 3 : this.take(7) + 11;
            if (num + times > total) throw invalid("more codes than there can be");
            codeLengths.fill(repeated, num, num += times);
        }
        buildTree(dynLt, codeLengths, 0, hlit);
        buildTree(dynDt, codeLengths, hlit, hdist);
        this.block(dynLt, dynDt);
    }

    all() {
        for (let last = 0; last === 0;) {
            last = this.take(1);
            const type = this.take(2);
            if (type === 0) this.stored();
            else if (type === 1) this.block(fixedLt, fixedDt);
            else if (type === 2) this.dynamic();
            else throw invalid("no such type of block");
        }
        if (this.pos - (this.bits >> 3) > this.src.length) throw invalid("it is cut");
        return this.len === this.buf.length ? this.buf : this.buf.slice(0, this.len);
    }
}

const dynLt = newTree(LITERAL_OR_LENGTH);
const dynDt = newTree(DISTANCE);
const clcTree = newTree(CODE_LENGTH);
const codeLengths = new Uint8Array(288 + 32);

/** Inflate raw DEFLATE (RFC 1951) bytes, `size` of them once inflated when it is known. Returns a Uint8Array of its own. */
export function inflateRaw(source, size = 4 * source.length) {
    return new Inflater(source, size).all();
}
