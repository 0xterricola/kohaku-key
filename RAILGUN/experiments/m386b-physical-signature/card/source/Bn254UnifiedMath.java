/*
 * Decompiled with CFR 0.152.
 *
 * Could not load the following classes:
 *  javacard.framework.JCSystem
 *  javacard.framework.Util
 *  javacard.security.Key
 *  javacard.security.KeyPair
 *  javacard.security.RSAPublicKey
 *  javacardx.crypto.Cipher
 */
package im.status.keycard;

import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.Key;
import javacard.security.KeyPair;
import javacard.security.RSAPublicKey;
import javacardx.crypto.Cipher;

public class Bn254UnifiedMath {
    static final short KEY_SIZE = 256;
    static final short BYTE_SIZE = 32;
    static final short RSA_KEY_SIZE = 736;
    static final short RSA_BYTE_SIZE = 92;
    static final short MULT_OUT_SIZE = 64;
    private static final short MOD_DIGIT_LEN = 8;
    private static final short MOD_DDIGIT_LEN = 16;
    private static final short MOD_DIGIT_MASK = 255;
    private static final short MOD_DDIGIT_MASK = 32767;
    private byte[] tmp = JCSystem.makeTransientByteArray((short)308, (byte)1);
    private KeyPair multPair;
    private RSAPublicKey pow2;
    private final byte[] rsa5Modulus = new byte[] {
        (byte)0xC1, (byte)0x91, (byte)0x39, (byte)0xCB, (byte)0x84, (byte)0xC6, (byte)0x80, (byte)0xA6,
        (byte)0xE1, (byte)0x41, (byte)0x16, (byte)0xDA, (byte)0x06, (byte)0x05, (byte)0x61, (byte)0x74,
        (byte)0xA0, (byte)0xCF, (byte)0xA1, (byte)0x21, (byte)0xE6, (byte)0xE5, (byte)0xC2, (byte)0x45,
        (byte)0x0F, (byte)0x87, (byte)0xD6, (byte)0x4F, (byte)0xC0, (byte)0x00, (byte)0x00, (byte)0x04,
        (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00,
        (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00,
        (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00,
        (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x30, (byte)0x64, (byte)0x4E, (byte)0x72,
        (byte)0xE1, (byte)0x31, (byte)0xA0, (byte)0x29, (byte)0xB8, (byte)0x50, (byte)0x45, (byte)0xB6,
        (byte)0x81, (byte)0x81, (byte)0x58, (byte)0x5D, (byte)0x28, (byte)0x33, (byte)0xE8, (byte)0x48,
        (byte)0x79, (byte)0xB9, (byte)0x70, (byte)0x91, (byte)0x43, (byte)0xE1, (byte)0xF5, (byte)0x93,
        (byte)0xF0, (byte)0x00, (byte)0x00, (byte)0x01
    };
    private byte activeExponent = (byte)2;
    private Cipher multCipher;
    private static final short AREA1_OFF = 0;
    private static final short AREA2_OFF = 92;
    private static final short AREA3_OFF = 184;

    public Bn254UnifiedMath() {
        this.tmp[0] = 2;
        this.multPair = new KeyPair((byte)2, (short)736);
        this.multPair.genKeyPair();
        this.pow2 = (RSAPublicKey)this.multPair.getPublic();
        this.tmp[0] = (byte)2;
        this.pow2.setExponent(this.tmp, (short)0, (short)1);
        this.multCipher = Cipher.getInstance((byte)12, (boolean)false);
        this.pow2.setModulus(
            this.rsa5Modulus, (short)0, (short)92);
        this.multCipher.init((Key)this.pow2, (byte)2);
    }

    public void modAdd(byte[] a, short aOff, short aLen, byte[] b, short bOff, short bLen, byte[] n, short nOff, short nLen) {
        short carry = this.addBigInPlace(a, aOff, b, bOff, nLen);
        if (carry != 0 || this.ucmp256(a, aOff, n, nOff) >= 0) {
            this.subBigInPlace(a, aOff, n, nOff, nLen);
        }
    }

    
    
    private void ensureExponent(byte exponent) {
        if (this.activeExponent == exponent) return;

        this.tmp[0] = exponent;
        this.pow2.setExponent(
            this.tmp, (short)0, (short)1);
        this.multCipher.init((Key)this.pow2, (byte)2);
        this.activeExponent = exponent;
    }

    public void pow5Fast(
            byte[] input, short inputOffset,
            byte[] output, short outputOffset) {

        this.ensureExponent((byte)5);

        Util.arrayFillNonAtomic(
            this.tmp, (short)0, (short)92, (byte)0);

        Util.arrayCopyNonAtomic(
            input, inputOffset,
            this.tmp, (short)60, (short)32);

        this.multCipher.doFinal(
            this.tmp, (short)0, (short)92,
            this.tmp, (short)92);

        this.modRed(
            this.tmp, (short)92, (short)92,
            BN254_MODULUS, (short)0, (short)32);

        Util.arrayCopyNonAtomic(
            this.tmp, (short)152,
            output, outputOffset, (short)32);
    }

    public void modMul(
            byte[] a, short aOff, short aLen,
            byte[] b, short bOff, short bLen,
            byte[] n, short nOff, short nLen) {

        // This Poseidon backend operates on 32-byte BN254 limbs.
        if (aLen != (short)32 ||
            bLen != (short)32 ||
            nLen != (short)32) {
            javacard.framework.ISOException.throwIt((short)0x6A80);
        }

        // Exact 512-bit product using two RSA squarings.
        // The existing 308-byte scratch buffer already owns
        // the 64-byte product area at [120,184).
        this.mulWide(
            a, aOff,
            b, bOff,
            this.tmp, (short)120
        );

        // Preserve the established BN254 modular reduction.
        this.modRed(
            this.tmp, (short)120, (short)64,
            n, nOff, nLen
        );

        Util.arrayCopyNonAtomic(
            this.tmp, (short)152,
            a, aOff, (short)32
        );
    }


    public void modSub(byte[] a, short aOff, short aLen, byte[] b, short bOff, short bLen, byte[] n, short nOff, short nLen) {
        short borrow = this.subBigInPlace(a, aOff, b, bOff, nLen);
        if (borrow != 0) {
            this.addBigInPlace(a, aOff, n, nOff, nLen);
        }
    }

    public void modRed(byte[] a, short aOff, short aLen, byte[] n, short nOff, short nLen) {
        short divisionRound = 0;
        short firstDivisorDigit = (short)(n[0] & 0xFF);
        short divisorBitShift = (short)(Bn254UnifiedMath.highestBit((short)(firstDivisorDigit + 1)) - 1);
        byte secondDivisorDigit = n[1];
        byte thirdDivisorDigit = n[2];
        for (short divisorShift = (short)(aLen - nLen); divisorShift >= 0; divisorShift = (short)(divisorShift - 1)) {
            while (!Bn254UnifiedMath.shiftLesser(a, aOff, aLen, divisorShift, (short)(divisionRound > 0 ? divisionRound - 1 : 0), n, nLen)) {
                short divisorDigit;
                short dividendDigits = divisionRound == 0 ? (short)0 : (short)((short)a[(short)(aOff + divisionRound - 1)] << 8);
                if ((dividendDigits = (short)(dividendDigits | (short)(a[(short)(aOff + divisionRound)] & 0xFF))) < 0) {
                    dividendDigits = (short)(dividendDigits >>> 1 & 32767);
                    divisorDigit = (short)(firstDivisorDigit >>> 1 & 32767);
                } else {
                    short dividendBitShift = (short)(Bn254UnifiedMath.highestBit(dividendDigits) - 1);
                    short bitShift = dividendBitShift <= divisorBitShift ? dividendBitShift : divisorBitShift;
                    dividendDigits = Bn254UnifiedMath.shiftBits(dividendDigits, divisionRound < 63 ? a[(short)(aOff + divisionRound + 1)] : (byte)0, divisionRound < (short)(nLen - 2) ? a[(short)(aOff + divisionRound + 2)] : (byte)0, bitShift);
                    divisorDigit = Bn254UnifiedMath.shiftBits(firstDivisorDigit, secondDivisorDigit, thirdDivisorDigit, bitShift);
                }
                short multiple = (short)(dividendDigits / (short)(divisorDigit + 1));
                if (multiple < 1) {
                    multiple = 1;
                }
                this.timesMinus(a, aOff, aLen, divisorShift, multiple, n, nLen);
            }
            divisionRound = (short)(divisionRound + 1);
        }
    }

    private short ucmp256(byte[] a, short aOff, byte[] b, short bOff) {
        short gt = (short)0;
        short eq = (short)1;
        for (short i = (short)0; i < 32; i = (short)(i + 1)) {
            short l = (short)(a[(short)(aOff + i)] & 0xFF);
            short r = (short)(b[(short)(bOff + i)] & 0xFF);
            short d = (short)(r - l);
            short l_xor_r = (short)(l ^ r);
            short l_xor_d = (short)(l ^ d);
            short d_xored = (short)(d ^ (short)(l_xor_r & l_xor_d));
            gt = (short)(gt | d_xored >>> 15 & eq);
            eq = (short)(eq & (short)(l_xor_r - 1) >>> 15);
        }
        return (short)(gt + gt + eq - 1);
    }

    private short addBigInPlace(byte[] a, short aOff, byte[] b, short bOff, short len) {
        short carry = 0;
        for (short i = (short)(len - 1); i >= 0; i = (short)(i - 1)) {
            short sum = (short)((a[(short)(aOff + i)] & 0xFF) + (b[(short)(bOff + i)] & 0xFF) + carry);
            a[(short)(aOff + i)] = (byte)sum;
            carry = (short)(sum >> 8);
        }
        return carry;
    }

    private short subBigInPlace(byte[] a, short aOff, byte[] b, short bOff, short len) {
        short borrow = 0;
        for (short i = (short)(len - 1); i >= 0; i = (short)(i - 1)) {
            short diff = (short)((a[(short)(aOff + i)] & 0xFF) - (b[(short)(bOff + i)] & 0xFF) - borrow);
            a[(short)(aOff + i)] = (byte)diff;
            borrow = (short)((diff >> 8 & 1) != 0 ? 1 : 0);
        }
        return borrow;
    }

    private void divideBy2(byte[] value, short offset) {
        for (short i = (short)91; i >= 27; i = (short)(i - 1)) {
            short res = (short)((short)(value[(short)(offset + i)] & 0xFF) >> 1);
            short res2 = (short)((short)(value[(short)(offset + i - 1)] & 0xFF) << 7);
            value[(short)(offset + i)] = (byte)(res | res2);
        }
    }

    private static short highestBit(short x) {
        for (short i = 0; i < 16; i = (short)(i + 1)) {
            if (x < 0) {
                return i;
            }
            x = (short)(x << 1);
        }
        return 16;
    }

    private static short shiftBits(short high, byte middle, byte low, short shift) {
        high = (short)(high << shift);
        byte mask = (byte)(255 << (shift >= 8 ? 0 : 8 - shift));
        short bits = (short)((short)(middle & mask) & 0xFF);
        bits = shift > 8 ? (short)(bits << shift - 8) : (short)(bits >>> 8 - shift);
        high = (short)(high | bits);
        if (shift <= 8) {
            return high;
        }
        mask = (byte)(255 << 16 - shift);
        bits = (short)(((short)(low & mask) & 0xFF) >> 16 - shift);
        high = (short)(high | bits);
        return high;
    }

    private static boolean shiftLesser(byte[] value, short offset, short len, short shift, short start, byte[] n, short nLen) {
        short j = (short)(nLen + shift - len + start);
        short i = start;
        while (i < len) {
            short valShort = (short)(value[(short)(i + offset)] & 0xFF);
            short divisorShort = j >= 0 && j < nLen ? (short)(n[j] & 0xFF) : (short)0;
            if (valShort < divisorShort) {
                return true;
            }
            if (valShort > divisorShort) {
                return false;
            }
            i = (short)(i + 1);
            j = (short)(j + 1);
        }
        return false;
    }

    private void timesMinus(byte[] value, short offset, short len, short shift, short mult, byte[] n, short nLen) {
        short subtractionResult;
        short accu = 0;
        short i = (short)(len - 1 - shift);
        for (short j = (short)(nLen - 1); i >= 0 && j >= 0; i = (short)(i - 1), j = (short)(j - 1)) {
            accu = (short)(accu + (short)(mult * (n[j] & 0xFF)));
            subtractionResult = (short)((value[(short)(offset + i)] & 0xFF) - (accu & 0xFF));
            value[(short)(offset + i)] = (byte)(subtractionResult & 0xFF);
            accu = (short)(accu >> 8 & 0xFF);
            if (subtractionResult >= 0) continue;
            accu = (short)(accu + 1);
        }
        while (i >= 0 && accu != 0) {
            subtractionResult = (short)((value[(short)(offset + i)] & 0xFF) - (accu & 0xFF));
            value[(short)(offset + i)] = (byte)(subtractionResult & 0xFF);
            accu = (short)(accu >> 8 & 0xFF);
            if (subtractionResult < 0) {
                accu = (short)(accu + 1);
            }
            i = (short)(i - 1);
        }
    }


    private final byte[] BN254_MODULUS = new byte[] {
        (byte)0x30, (byte)0x64, (byte)0x4e, (byte)0x72,
        (byte)0xe1, (byte)0x31, (byte)0xa0, (byte)0x29,
        (byte)0xb8, (byte)0x50, (byte)0x45, (byte)0xb6,
        (byte)0x81, (byte)0x81, (byte)0x58, (byte)0x5d,
        (byte)0x28, (byte)0x33, (byte)0xe8, (byte)0x48,
        (byte)0x79, (byte)0xb9, (byte)0x70, (byte)0x91,
        (byte)0x43, (byte)0xe1, (byte)0xf5, (byte)0x93,
        (byte)0xf0, (byte)0x00, (byte)0x00, (byte)0x01
    };


    // Public canonical BN254 field elements only.
    // Uses the existing RSA exponent-2 engine.
    // The same underlying 308-byte workspace is reused.
    public void squareFast(
            byte[] input, short inputOffset,
            byte[] output, short outputOffset) {
        this.ensureExponent((byte)2);


        Util.arrayFillNonAtomic(
            this.tmp, (short)0, (short)92, (byte)0);

        Util.arrayCopyNonAtomic(
            input, inputOffset,
            this.tmp, (short)60, (short)32);

        this.multCipher.doFinal(
            this.tmp, (short)0, (short)92,
            this.tmp, (short)92);

        // The exact 512-bit square occupies bytes 120..183.
        this.modRed(
            this.tmp, (short)120, (short)64,
            BN254_MODULUS, (short)0, (short)32);

        Util.arrayCopyNonAtomic(
            this.tmp, (short)152,
            output, outputOffset, (short)32);
    }



    public void mulWide(
            byte[] a, short aOff,
            byte[] b, short bOff,
            byte[] out, short outOff) {
        this.ensureExponent((byte)2);


        // First RSA square: (a + b)^2.
        // Canonical BN254 operands have a 255-bit maximum sum.
        Util.arrayFillNonAtomic(
            this.tmp, (short)0, (short)92, (byte)0);

        Util.arrayCopyNonAtomic(
            a, aOff, this.tmp, (short)60, (short)32);

        this.tmp[59] = (byte)this.addBigInPlace(
            this.tmp, (short)60,
            b, bOff, (short)32);

        this.multCipher.doFinal(
            this.tmp, (short)0, (short)92,
            this.tmp, (short)92);

        // Second RSA square: |a - b|^2.
        // Compute the unsigned absolute difference explicitly.
        short order = 0;

        for (short i = 0; i < 32; i++) {
            short av = (short)(a[(short)(aOff+i)] & 255);
            short bv = (short)(b[(short)(bOff+i)] & 255);

            if (av != bv) {
                order = (short)(av > bv ? 1 : -1);
                break;
            }
        }

        Util.arrayFillNonAtomic(
            this.tmp, (short)0, (short)92, (byte)0);

        short borrow = 0;

        for (short i = 31; i >= 0; i--) {
            short av = (short)(a[(short)(aOff+i)] & 255);
            short bv = (short)(b[(short)(bOff+i)] & 255);

            short left = order < 0 ? bv : av;
            short right = order < 0 ? av : bv;

            short delta = (short)(left - right - borrow);

            if (delta < 0) {
                delta = (short)(delta + 256);
                borrow = 1;
            } else {
                borrow = 0;
            }

            this.tmp[(short)(60+i)] = (byte)delta;
        }

        if (borrow != 0) {
            javacard.framework.ISOException.throwIt((short)0x6F43);
        }

        this.multCipher.doFinal(
            this.tmp, (short)0, (short)92,
            this.tmp, (short)184);

        // ((a+b)^2 - |a-b|^2) / 4 = a*b.
        if (this.subBigInPlace(
                this.tmp, (short)92,
                this.tmp, (short)184,
                (short)92) != 0) {
            javacard.framework.ISOException.throwIt((short)0x6F44);
        }

        this.divideBy2(this.tmp, (short)92);
        this.divideBy2(this.tmp, (short)92);

        // Exact 512-bit product, no modular reduction.
        Util.arrayCopyNonAtomic(
            this.tmp, (short)120,
            out, outOff, (short)64);
    }




    // Dedicated public-field arithmetic.
    // Existing RSA engine and private math scratch.

    private static void batchCheck(boolean ok) {
        if (!ok)
            javacard.framework.ISOException.throwIt(
                (short)0x6A80
            );
    }

    public void batchRequireCanonical(
            byte[] a,short off) {

        for (short i=0;i<(short)32;i++) {

            short x=(short)(
                a[(short)(off+i)] & 255
            );

            short y=(short)(
                BN254_MODULUS[i] & 255
            );

            if (x<y) return;
            if (x>y) break;
        }

        batchCheck(false);
    }

    public void batchSquareAdd(
            byte[] a,short ao,
            byte[] b,short bo,
            byte[] acc) {

        batchRequireCanonical(a,ao);

        if (b!=null)
            batchRequireCanonical(b,bo);

        batchCheck(acc.length==(short)64);

        ensureExponent((byte)2);

        Util.arrayFillNonAtomic(
            tmp,(short)0,(short)92,(byte)0
        );

        Util.arrayCopyNonAtomic(
            a,ao,tmp,(short)60,(short)32
        );

        if (b!=null) {

            short carry=0;

            for (short i=31;i>=0;i--) {

                short z=(short)(
                    (tmp[(short)(60+i)] & 255)
                    +(b[(short)(bo+i)] & 255)
                    +carry
                );

                tmp[(short)(60+i)]=(byte)z;
                carry=(short)(z>>8);
            }

            batchCheck(carry==0);
        }

        short produced=multCipher.doFinal(
            tmp,(short)0,(short)92,
            tmp,(short)92
        );

        batchCheck(produced==(short)92);

        byte high=0;

        for (short i=92;i<120;i++)
            high|=tmp[i];

        batchCheck(high==0);

        short carry=0;

        for (short i=63;i>=0;i--) {

            short z=(short)(
                (acc[i] & 255)
                +(tmp[(short)(120+i)] & 255)
                +carry
            );

            acc[i]=(byte)z;
            carry=(short)(z>>8);
        }

        batchCheck(carry==0);
    }

    public void batchSubtract(
            byte[] acc,
            byte[] operand,short off) {

        short borrow=0;

        for (short i=63;i>=0;i--) {

            short z=(short)(
                (acc[i] & 255)
                -(operand[(short)(off+i)] & 255)
                -borrow
            );

            acc[i]=(byte)z;
            borrow=(short)(z<0 ? 1 : 0);
        }

        batchCheck(borrow==0);
    }

    public void batchHalfReduce(
            byte[] acc,
            byte[] out,short off) {

        batchCheck((acc[63] & 1)==0);

        short carry=0;

        for (short i=0;i<64;i++) {

            short value=(short)(acc[i] & 255);

            acc[i]=(byte)(
                (value>>1)|(carry<<7)
            );

            carry=(short)(value & 1);
        }

        batchCheck(carry==0);

        Util.arrayCopyNonAtomic(
            acc,(short)0,tmp,(short)120,(short)64
        );

        modRed(
            tmp,(short)120,(short)64,
            BN254_MODULUS,(short)0,(short)32
        );

        Util.arrayCopyNonAtomic(
            tmp,(short)152,out,off,(short)32
        );

        batchRequireCanonical(out,off);
    }

}
