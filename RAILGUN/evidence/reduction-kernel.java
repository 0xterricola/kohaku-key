package research.barrett;

import javacard.framework.*;

final class Bn254UnifiedMath {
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

    static void barrettReduce512(
            byte[] a, short off,
            byte[] modulus, short nOff,
            byte[] reciprocal) {

        short carry=0;
        short q0=0;
        short q1=0;

        // q1 * reciprocal, one column at a time.
        // Quotient digits overwrite expired input digits.
        for (short k=0; k<66; k++) {

            short lo=(short)(carry&255);
            short hi=(short)(carry>>>8);

            short first=(short)(k>32?k-32:0);
            short last=(short)(k<32?k:32);

            for (short i=first; i<=last; i++) {

                short product=(short)(
                    (a[(short)(off+32-i)]&255) *
                    (reciprocal[(short)(32-k+i)]&255)
                );

                lo=(short)(lo+(product&255));

                hi=(short)(
                    hi+((product>>>8)&255)+(lo>>>8)
                );

                lo=(short)(lo&255);
            }

            carry=hi;

            if (k>=33) {

                short j=(short)(k-33);

                if (j==0) {
                    q0=lo;
                } else if (j==1) {
                    q1=lo;
                } else {
                    a[(short)(off+32-j)]=(byte)lo;
                }
            }
        }

        // Low 33 bytes of q*p. Subtract each byte
        // directly from the original low remainder.
        carry=0;
        short borrow=0;

        for (short k=0; k<33; k++) {

            short lo=(short)(carry&255);
            short hi=(short)(carry>>>8);

            short first=(short)(k>31?k-31:0);

            for (short i=first; i<=k; i++) {

                short digit;

                if (i==0) {
                    digit=q0;
                } else if (i==1) {
                    digit=q1;
                } else {
                    digit=(short)(
                        a[(short)(off+32-i)]&255
                    );
                }

                short product=(short)(
                    digit *
                    (modulus[
                        (short)(nOff+31-k+i)
                    ]&255)
                );

                lo=(short)(lo+(product&255));

                hi=(short)(
                    hi+((product>>>8)&255)+(lo>>>8)
                );

                lo=(short)(lo&255);
            }

            carry=hi;

            short pos=(short)(off+63-k);

            short t=(short)(
                (a[pos]&255)-lo-borrow
            );

            a[pos]=(byte)t;
            borrow=(short)((t>>8)&1);
        }

        // Two fixed correction passes.
        // First calculate borrow, then subtract by mask.
        for (short pass=0; pass<2; pass++) {

            borrow=0;

            for (short k=0; k<33; k++) {

                short digit=(short)(
                    k<32 ?
                    (modulus[(short)(nOff+31-k)]&255) :
                    0
                );

                short t=(short)(
                    (a[(short)(off+63-k)]&255)
                    -digit-borrow
                );

                borrow=(short)((t>>8)&1);
            }

            short mask=(short)(borrow-1);

            borrow=0;

            for (short k=0; k<33; k++) {

                short digit=(short)(
                    k<32 ?
                    (modulus[(short)(nOff+31-k)]&255) :
                    0
                );

                short pos=(short)(off+63-k);

                short t=(short)(
                    (a[pos]&255)-(digit&mask)-borrow
                );

                a[pos]=(byte)t;
                borrow=(short)((t>>8)&1);
            }
        }

        // Restore the original 64-byte reduction contract.
        // Byte 31 is already zero for a canonical residue.
        for (short i=0; i<31; i++) {
            a[(short)(off+i)]=(byte)0;
        }

        q0=q1=carry=borrow=0;
    }
}
