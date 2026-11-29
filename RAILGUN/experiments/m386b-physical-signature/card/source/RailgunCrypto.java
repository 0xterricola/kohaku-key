
package im.status.keycard;

import im.status.keycard.math.BigNumberMath;
import javacard.framework.JCSystem;
import javacard.security.RandomData;

public final class RailgunCrypto {
    final RandomData random;
    final BigNumberMath bigMath;
    final byte[] scratch;

    RailgunCrypto() {
        random = RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
        scratch = JCSystem.makeTransientByteArray(
            (short)192, JCSystem.CLEAR_ON_DESELECT
        );
        bigMath = new BigNumberMath();
    }

    boolean isZero256(byte[] data, short offset) {
        byte aggregate = 0;
        for (short i = 0; i < 32; i++) {
            aggregate |= data[(short)(offset + i)];
        }
        return aggregate == 0;
    }


    /**
     * Canonical modular addition for reduced 256-bit operands.
     *
     * Compensates for BigNumberMath.modAdd returning the
     * modulus itself when the sum equals the modulus.
     *
     * No additional arrays or native crypto objects.
     */
    public static void modAddCanonical(
        im.status.keycard.math.BigNumberMath math,
        byte[] a, short aOff, short aLen,
        byte[] b, short bOff, short bLen,
        byte[] p, short pOff, short pLen
    ) {
        if (aLen != (short)32 ||
            bLen != (short)32 ||
            pLen != (short)32) {
            javacard.framework.ISOException.throwIt(
                javacard.framework.ISO7816.SW_WRONG_LENGTH
            );
        }

        math.modAdd(
            a, aOff, aLen,
            b, bOff, bLen,
            p, pOff, pLen
        );

        short diff = (short)0;

        for (short i = 0; i < (short)32; i++) {
            short ai = (short)(aOff + i);
            short pi = (short)(pOff + i);

            short x = (short)a[ai];
            short y = (short)p[pi];
            short delta = (short)(x ^ y);

            diff = (short)(diff | delta);
        }

        short negative = (short)(-diff);
        short signBits = (short)(diff | negative);
        short keep = (short)(signBits >> (short)15);

        for (short i = 0; i < (short)32; i++) {
            short off = (short)(aOff + i);
            short value = (short)a[off];
            short selected = (short)(value & keep);

            a[off] = (byte)selected;
        }
    }

}
