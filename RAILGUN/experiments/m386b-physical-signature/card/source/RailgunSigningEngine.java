
package im.status.keycard;

import javacard.framework.*;
import im.status.keycard.math.BigNumberMath;


final class RailgunSigningEngine {
    private static final short WIDTH = 32;

    // APDU workspace:
    // 0..31    u1 / output x1
    // 32..63   Y1 / output y1
    // 64..95   u2 / output x2
    // 96..127  Y2 / output y2
    // 128..159 inversion accumulator, then inv2
    // 160..191 intermediate
    // 192..223 inversion base, then inv1
    // 224..255 multiplication temporary

    private static final byte[] MODULUS = { (byte)0x30, (byte)0x64, (byte)0x4E, (byte)0x72, (byte)0xE1, (byte)0x31, (byte)0xA0, (byte)0x29, (byte)0xB8, (byte)0x50, (byte)0x45, (byte)0xB6, (byte)0x81, (byte)0x81, (byte)0x58, (byte)0x5D, (byte)0x28, (byte)0x33, (byte)0xE8, (byte)0x48, (byte)0x79, (byte)0xB9, (byte)0x70, (byte)0x91, (byte)0x43, (byte)0xE1, (byte)0xF5, (byte)0x93, (byte)0xF0, (byte)0x00, (byte)0x00, (byte)0x01 };
    private static final byte[] EXPONENT = { (byte)0x30, (byte)0x64, (byte)0x4E, (byte)0x72, (byte)0xE1, (byte)0x31, (byte)0xA0, (byte)0x29, (byte)0xB8, (byte)0x50, (byte)0x45, (byte)0xB6, (byte)0x81, (byte)0x81, (byte)0x58, (byte)0x5D, (byte)0x28, (byte)0x33, (byte)0xE8, (byte)0x48, (byte)0x79, (byte)0xB9, (byte)0x70, (byte)0x91, (byte)0x43, (byte)0xE1, (byte)0xF5, (byte)0x93, (byte)0xEF, (byte)0xFF, (byte)0xFF, (byte)0xFF };
    private static final byte[] SHIFT = { (byte)0x10, (byte)0x21, (byte)0x6F, (byte)0x7B, (byte)0xA0, (byte)0x65, (byte)0xE0, (byte)0x0D, (byte)0xE8, (byte)0x1A, (byte)0xC1, (byte)0xE7, (byte)0x80, (byte)0x80, (byte)0x72, (byte)0xC9, (byte)0xB8, (byte)0x11, (byte)0x4D, (byte)0x6D, (byte)0x7D, (byte)0xE8, (byte)0x7A, (byte)0xDB, (byte)0x16, (byte)0xA0, (byte)0xA7, (byte)0x31, (byte)0x50, (byte)0x00, (byte)0xDB, (byte)0xA9 };

    private static final byte[] ONE = {
        0,0,0,0,0,0,0,0,
        0,0,0,0,0,0,0,0,
        0,0,0,0,0,0,0,0,
        0,0,0,0,0,0,0,1
    };


    private static final byte[] EDWARDS_A = {
        (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x02, (byte)0x92, (byte)0xFC
    };
    private static final byte[] EDWARDS_D = {
        (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x00, (byte)0x02, (byte)0x92, (byte)0xF8
    };


    private final RailgunCrypto crypto;
    private final RailgunEC ec;
    private final RailgunBjjSigner signer;
    private final byte[] phase;
    private final byte[] approvedMessage;

    private final BigNumberMath math;

    
    private final StreamingPoseidonCore poseidon;

    private static final byte IDLE = 0;
    private static final byte COMMITTED = 1;
    private static final byte APPROVED = 2;
    private static final byte HASHING = 3;


    RailgunSigningEngine() {
        crypto = new RailgunCrypto();
        ec = new RailgunEC(crypto.bigMath);
        signer = new RailgunBjjSigner(crypto, ec);
        math = crypto.bigMath;
        
        poseidon = new StreamingPoseidonCore();

        phase = JCSystem.makeTransientByteArray(
            (short)1, JCSystem.CLEAR_ON_DESELECT
        );

        approvedMessage = JCSystem.makeTransientByteArray(
            (short)32, JCSystem.CLEAR_ON_DESELECT
        );

    }

    private void mul(
        byte[] b, short a, short right, short dst
    ) {
        Util.arrayCopyNonAtomic(b, a, b, (short)224, WIDTH);

        math.modMul(
            b, (short)224, WIDTH,
            b, right, WIDTH,
            MODULUS, (short)0, WIDTH
        );

        Util.arrayCopyNonAtomic(b, (short)224, b, dst, WIDTH);
    }

    private void addOne(byte[] b, short off) {
        RailgunCrypto.modAddCanonical(math, 
            b, off, WIDTH,
            ONE, (short)0, WIDTH,
            MODULUS, (short)0, WIDTH
        );
    }

    private void subOne(byte[] b, short off) {
        math.modSub(
            b, off, WIDTH,
            ONE, (short)0, WIDTH,
            MODULUS, (short)0, WIDTH
        );
    }

    private static boolean canonical(byte[] b, short off) {
        for (short i = 0; i < WIDTH; i++) {
            short x = (short)(b[(short)(off+i)] & 255);
            short p = (short)(MODULUS[i] & 255);
            if (x < p) return true;
            if (x > p) return false;
        }
        return false;
    }

    private static boolean nonzero(byte[] b, short off) {
        byte value = 0;
        for (short i = 0; i < WIDTH; i++) {
            value |= b[(short)(off+i)];
        }
        return value != 0;
    }


    // Validate a*x^2 + y^2 = 1 + d*x^2*y^2 (mod p).
    // Scratch: 128..223; multiply temporary: 224..255.
    private void validateEdwards(byte[] b, short off) {
        short x = off;
        short y = (short)(off + WIDTH);

        // x^2 and y^2.
        mul(b, x, x, (short)128);
        mul(b, y, y, (short)160);

        // x^2*y^2.
        mul(b, (short)128, (short)160, (short)192);

        // Left = a*x^2 + y^2.
        math.modMul(
            b, (short)128, WIDTH,
            EDWARDS_A, (short)0, WIDTH,
            MODULUS, (short)0, WIDTH
        );
        RailgunCrypto.modAddCanonical(math, 
            b, (short)128, WIDTH,
            b, (short)160, WIDTH,
            MODULUS, (short)0, WIDTH
        );

        // Right = 1 + d*x^2*y^2.
        math.modMul(
            b, (short)192, WIDTH,
            EDWARDS_D, (short)0, WIDTH,
            MODULUS, (short)0, WIDTH
        );
        RailgunCrypto.modAddCanonical(math, 
            b, (short)192, WIDTH,
            ONE, (short)0, WIDTH,
            MODULUS, (short)0, WIDTH
        );

        byte difference = 0;
        for (short i = 0; i < WIDTH; i++) {
            difference |= (byte)(
                b[(short)(128 + i)] ^
                b[(short)(192 + i)]
            );
        }

        if (difference != 0) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }


    // Input: two 65-byte Weierstrass points.
    // Output: four 32-byte Edwards coordinates at offset zero.
    private void convert(byte[] b, boolean useWitness) {
        // Move input left in ascending order.
        // Earlier moves cannot corrupt the next source.
        Util.arrayCopyNonAtomic(b, (short)6, b, (short)0, WIDTH);
        Util.arrayCopyNonAtomic(b, (short)38, b, (short)32, WIDTH);
        Util.arrayCopyNonAtomic(b, (short)71, b, (short)64, WIDTH);
        Util.arrayCopyNonAtomic(b, (short)103, b, (short)96, WIDTH);

        for (short off = 0; off < (short)128; off += WIDTH) {
            if (!canonical(b, off)) {
                ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            }
        }

        // X -> u = X - 168698/3 (mod p).
        math.modSub(
            b, (short)0, WIDTH,
            SHIFT, (short)0, WIDTH,
            MODULUS, (short)0, WIDTH
        );
        math.modSub(
            b, (short)64, WIDTH,
            SHIFT, (short)0, WIDTH,
            MODULUS, (short)0, WIDTH
        );

        
        if (useWitness) {
            Util.arrayCopyNonAtomic(
                b, (short)160, b, (short)128, WIDTH
            );

            if (!canonical(b, (short)128) ||
                !nonzero(b, (short)128)) {
                ISOException.throwIt(
                    ISO7816.SW_WRONG_DATA
                );
            }
        }

        // d1 = Y1*(u1+1) mod p, in slot 160.
        Util.arrayCopyNonAtomic(b, (short)0, b, (short)160, WIDTH);
        addOne(b, (short)160);
        mul(b, (short)160, (short)32, (short)160);

        // d2 = Y2*(u2+1) mod p, in slot 192.
        Util.arrayCopyNonAtomic(b, (short)64, b, (short)192, WIDTH);
        addOne(b, (short)192);
        mul(b, (short)192, (short)96, (short)192);

        if (!nonzero(b, (short)160) ||
            !nonzero(b, (short)192)) {
            ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }

        // base = d1*d2, overwriting d2.
        mul(b, (short)160, (short)192, (short)192);

        
        if (useWitness) {
            // Verify the public inverse against the
            // internally reconstructed denominator.
            mul(
                b, (short)128,
                (short)192, (short)160
            );

            if (Util.arrayCompare(
                    b, (short)160,
                    ONE, (short)0, WIDTH
                ) != (byte)0) {

                ISOException.throwIt(
                    ISO7816.SW_WRONG_DATA
                );
            }

        } else {
// accumulator = 1.
        Util.arrayFillNonAtomic(b, (short)128, WIDTH, (byte)0);
        b[159] = 1;

        // One Fermat inversion using p-2.
        for (short bit = 0; bit < (short)254; bit++) {
            short index = (short)(31 - (bit >> 3));
            byte mask = (byte)(1 << (bit & 7));

            if ((EXPONENT[index] & mask) != 0) {
                mul(b, (short)128, (short)192, (short)128);
            }

            if (bit != (short)253) {
                mul(b, (short)192, (short)192, (short)192);
            }
        }

        
        }

        // Recompute d2; derive inv1 in slot 192.
        Util.arrayCopyNonAtomic(b, (short)64, b, (short)160, WIDTH);
        addOne(b, (short)160);
        mul(b, (short)160, (short)96, (short)160);
        mul(b, (short)128, (short)160, (short)192);

        // Recompute d1; derive inv2 in slot 128.
        Util.arrayCopyNonAtomic(b, (short)0, b, (short)160, WIDTH);
        addOne(b, (short)160);
        mul(b, (short)160, (short)32, (short)160);
        mul(b, (short)128, (short)160, (short)128);

        // First point:
        // x1 = u1*(u1+1)*inv1
        Util.arrayCopyNonAtomic(b, (short)0, b, (short)160, WIDTH);
        addOne(b, (short)160);
        mul(b, (short)0, (short)160, (short)160);
        mul(b, (short)160, (short)192, (short)160);

        // y1 = (u1-1)*Y1*inv1.
        subOne(b, (short)0);
        mul(b, (short)0, (short)32, (short)0);
        mul(b, (short)0, (short)192, (short)0);

        Util.arrayCopyNonAtomic(b, (short)0, b, (short)32, WIDTH);
        Util.arrayCopyNonAtomic(b, (short)160, b, (short)0, WIDTH);

        // Second point:
        // x2 = u2*(u2+1)*inv2
        Util.arrayCopyNonAtomic(b, (short)64, b, (short)160, WIDTH);
        addOne(b, (short)160);
        mul(b, (short)64, (short)160, (short)160);
        mul(b, (short)160, (short)128, (short)160);

        // y2 = (u2-1)*Y2*inv2.
        subOne(b, (short)64);
        mul(b, (short)64, (short)96, (short)64);
        mul(b, (short)64, (short)128, (short)64);

        Util.arrayCopyNonAtomic(b, (short)64, b, (short)96, WIDTH);
        Util.arrayCopyNonAtomic(b, (short)160, b, (short)64, WIDTH);

        // Validate both converted points before returning them.
        validateEdwards(b, (short)0);
        validateEdwards(b, (short)64);


    }



    static boolean owns(byte ins) {
        short value = (short)(ins & 0xFF);
        return value >= (short)0xB0 &&
               value <= (short)0xBC;
    }

    void onSelect() {
        signer.onSelect();
        revoke();
    }


    void revoke() {

        phase[0] = IDLE;

        Util.arrayFillNonAtomic(
            approvedMessage,(short)0,(short)32,(byte)0
        );

        try {
            poseidon.abort();
        } finally {
            try {
                signer.discardSession();
            } finally {
                clearScratch();
            }
        }
    }


    private void clearScratch() {
        Util.arrayFillNonAtomic(
            crypto.scratch,
            (short)0,
            (short)crypto.scratch.length,
            (byte)0
        );
    }

    void clear() {
        revoke();
        signer.clear();
        signer.discardSession();
        clearScratch();
    }

    private static void requireLength(
        short received, short expected
    ) {
        if (received != expected) {
            ISOException.throwIt(
                ISO7816.SW_WRONG_LENGTH
            );
        }
    }

    private static void requireZeroParameters(
        byte p1, byte p2
    ) {
        if (p1 != 0 || p2 != 0) {
            ISOException.throwIt(
                ISO7816.SW_WRONG_P1P2
            );
        }
    }

    // Called exclusively by Keycard's secured dispatcher.
    // No raw APDU transport or credential input.
    short process(byte[] b) {
        try {
            return dispatch(b);
        } catch (RuntimeException e) {
            revoke();
            throw e;
        }
    }


    private short dispatch(byte[] b) {

        byte ins = b[1];
        byte p1 = b[2];
        byte p2 = b[3];
        short received = (short)(b[4] & 0xFF);

        if (b[0] != (byte)0x80)
            ISOException.throwIt(
                ISO7816.SW_CLA_NOT_SUPPORTED
            );

        requireZeroParameters(p1,p2);

        if (received > (short)(b.length-5))
            ISOException.throwIt(
                ISO7816.SW_WRONG_LENGTH
            );

        if (ins == (byte)0xBC) {
            revoke();
            requireLength(received,(short)0);
            return signer.generateKey(b);
        }

        if (ins == (byte)0xB1) {
            revoke();
            requireLength(received,(short)0);
            return signer.getPublic(b);
        }

        if (ins == (byte)0xB2) {
            revoke();
            requireLength(received,(short)0);

            short result = signer.commit(b);

            phase[0] = COMMITTED;
            return result;
        }

        if (ins == (byte)0xBB) {

            requireLength(received,(short)32);
            requirePhase(COMMITTED);

            if (!canonical(b,(short)5))
                ISOException.throwIt(
                    ISO7816.SW_WRONG_DATA
                );

            Util.arrayCopyNonAtomic(
                b,(short)5,
                approvedMessage,(short)0,
                (short)32
            );

            phase[0] = APPROVED;
            return 0;
        }

        if (ins == (byte)0xB9) {

            
            if (received != (short)32 &&
                received != (short)64) {

                ISOException.throwIt(
                    ISO7816.SW_WRONG_LENGTH
                );
            }

            requirePhase(APPROVED);

            if (b.length < (short)256)
                ISOException.throwIt(
                    ISO7816.SW_WRONG_LENGTH
                );

            if (Util.arrayCompare(
                    b,(short)5,
                    approvedMessage,(short)0,
                    (short)32
                ) != 0)
                ISOException.throwIt(
                    ISO7816.SW_WRONG_DATA
                );

            phase[0] = HASHING;

            
            boolean useWitness =
                received == (short)64;

            if (useWitness) {
                // Preserve the public witness outside
                // the two internal point output slots.
                Util.arrayCopyNonAtomic(
                    b, (short)37,
                    b, (short)160, WIDTH
                );
            }

            signer.writeInternalChallengePoints(b);


            convert(b, useWitness);

            Util.arrayCopyNonAtomic(
                approvedMessage,(short)0,
                b,(short)128,(short)32
            );

            poseidon.start(b,(short)0);

            Util.arrayFillNonAtomic(
                approvedMessage,(short)0,(short)32,(byte)0
            );

            clearScratch();

            return 0;
        }

        if (ins == (byte)0xB8) {

            requirePhase(HASHING);

            if (received < 3 || received > 202)
                ISOException.throwIt(
                    ISO7816.SW_WRONG_LENGTH
                );

            poseidon.append(
                b,(short)5,received
            );

            return 0;
        }

        if (ins == (byte)0xB7) {

            requireLength(received,(short)0);
            requirePhase(HASHING);

            boolean complete = poseidon.advance();

            if (!complete)
                return 0;

            phase[0] = IDLE;

            try {
                poseidon.finish(b,(short)5);

                crypto.bigMath.modRed(
                    b,(short)5,(short)32,
                    RailgunBabyJubJub.R,
                    (short)0,(short)32
                );

                b[2] = 0;
                b[3] = 0;
                b[4] = 32;

                return signer.respondToInternalChallenge(b);

            } finally {
                revoke();
            }
        }

        ISOException.throwIt(
            ISO7816.SW_INS_NOT_SUPPORTED
        );

        return 0;
    }

    private void requirePhase(byte expected) {
        if (phase[0] != expected)
            ISOException.throwIt(
                ISO7816.SW_CONDITIONS_NOT_SATISFIED
            );
    }

}
