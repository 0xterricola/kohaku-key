
package im.status.keycard;

import javacard.framework.*;
import javacard.security.*;
import im.status.keycard.math.BigNumberMath;

final class RailgunEC {
    static final byte[] GX = {(byte)0x1F,(byte)0xDE,(byte)0x0A,(byte)0x3C,(byte)0xAC,(byte)0x7C,(byte)0xB4,(byte)0x6B,(byte)0x36,(byte)0xC7,(byte)0x9F,(byte)0x4C,(byte)0x0A,(byte)0x7A,(byte)0x73,(byte)0x2E,(byte)0x38,(byte)0xC2,(byte)0xC7,(byte)0xEE,(byte)0x9A,(byte)0xC4,(byte)0x1F,(byte)0x44,(byte)0x39,(byte)0x2A,(byte)0x07,(byte)0xB7,(byte)0x48,(byte)0xA0,(byte)0x86,(byte)0x9F};
static final byte[] GY2 = {(byte)0x14,(byte)0x19,(byte)0xEB,(byte)0x00,(byte)0x12,(byte)0x3C,(byte)0x7A,(byte)0xF6,(byte)0x4C,(byte)0xA5,(byte)0xCA,(byte)0x42,(byte)0xEC,(byte)0xB2,(byte)0x60,(byte)0xA1,(byte)0xA5,(byte)0x66,(byte)0x8A,(byte)0x7E,(byte)0xCE,(byte)0x20,(byte)0x18,(byte)0xDC,(byte)0x38,(byte)0xEB,(byte)0xA2,(byte)0xDF,(byte)0xDA,(byte)0xD5,(byte)0x54,(byte)0xC1};
static final byte[] NEG_GY = {(byte)0x10,(byte)0x29,(byte)0xDD,(byte)0x71,(byte)0x80,(byte)0xB0,(byte)0x82,(byte)0xCD,(byte)0xB0,(byte)0x64,(byte)0x96,(byte)0xFD,(byte)0x83,(byte)0x63,(byte)0xBB,(byte)0x7B,(byte)0x26,(byte)0x6D,(byte)0x7C,(byte)0xB1,(byte)0x6C,(byte)0x52,(byte)0x7F,(byte)0x04,(byte)0x36,(byte)0xB6,(byte)0xCF,(byte)0x47,(byte)0xD6,(byte)0xAC,(byte)0xF6,(byte)0x57};
static final byte[] INV = {(byte)0x30,(byte)0x2B,(byte)0xEE,(byte)0xC3,(byte)0x21,(byte)0xCE,(byte)0xD8,(byte)0x05,(byte)0xD7,(byte)0x6D,(byte)0x78,(byte)0x06,(byte)0x68,(byte)0x06,(byte)0x13,(byte)0x6F,(byte)0x1A,(byte)0xE8,(byte)0xC7,(byte)0x7F,(byte)0x70,(byte)0x24,(byte)0x51,(byte)0x86,(byte)0xA0,(byte)0xB2,(byte)0x63,(byte)0xEE,(byte)0xEE,(byte)0xBD,(byte)0xA4,(byte)0xC1};

    private static final short X = 0;
    private static final short Z = 32;
    private static final short T = 64;
    private static final short U = 96;
    private static final short V = 128;
    private static final short K = 160;
    private static final short N = 32;

    private final byte[] t;
    private final ECPrivateKey key;
    private final KeyAgreement ka;
    private final BigNumberMath math;

    RailgunEC(BigNumberMath math) {
        this.math = math;

        t = JCSystem.makeTransientByteArray(
            (short)192, JCSystem.CLEAR_ON_DESELECT
        );

        key = (ECPrivateKey) KeyBuilder.buildKey(
            KeyBuilder.TYPE_EC_FP_PRIVATE_TRANSIENT_DESELECT,
            (short)256, false
        );

        ka = KeyAgreement.getInstance((byte)3, false);
    }

    private void copy(short dst, short from) {
        Util.arrayCopyNonAtomic(t, from, t, dst, N);
    }

    private void mul(short dst, byte[] rhs, short off) {
        math.modMul(
            t, dst, N, rhs, off, N,
            RailgunBabyJubJub.FP, (short)0, N
        );
    }

    private void add(short dst, byte[] rhs, short off) {
        RailgunCrypto.modAddCanonical(
            math, t, dst, N, rhs, off, N,
            RailgunBabyJubJub.FP, (short)0, N
        );
    }

    private void sub(short dst, byte[] rhs, short off) {
        math.modSub(
            t, dst, N, rhs, off, N,
            RailgunBabyJubJub.FP, (short)0, N
        );
    }

    private void xmul(short dst) {
        key.setS(t, K, N);
        ka.init(key);

        short n = ka.generateSecret(
            RailgunBabyJubJub.G,
            (short)0, (short)65, t, dst
        );

        if (n != N)
            ISOException.throwIt((short)0x6F4F);
    }

    short multiplyBase(
        byte[] scalar, short off,
        byte[] out, short outOff
    ) {
        try {
            Util.arrayCopyNonAtomic(
                scalar, off, t, K, N
            );

            short borrow = 0;
            short aggregate = 0;

            for (short i = 31; i >= 0; i--) {
                short value =
                    (short)(t[(short)(K+i)] & 255);

                aggregate = (short)(aggregate | value);

                short d = (short)(
                    value -
                    (short)(RailgunBabyJubJub.R[i] & 255)
                    - borrow
                );

                borrow = (short)((d >> 8) & 1);
            }

            if (aggregate == 0 || borrow == 0)
                ISOException.throwIt((short)0x6A80);

            RailgunBabyJubJub.setCurveParameters(key);

            // First native multiplication: x(kG).
            xmul(X);

            // Compute k+1 in fixed-width storage.
            short carry = 1;

            for (short i = 31; i >= 0; i--) {
                short pos = (short)(K+i);

                short v = (short)(
                    (t[pos] & 255) + carry
                );

                t[pos] = (byte)v;
                carry = (short)(v >>> 8);
            }

            // Detect k+1 == l without branching on the scalar.
            short diff = 0;

            for (short i = 0; i < N; i++) {
                diff = (short)(diff |
                    (short)((t[(short)(K+i)] ^
                    RailgunBabyJubJub.R[i]) & 255));
            }

            short normal = (short)(
                (short)(diff | (short)-diff) >> 15
            );

            short boundary = (short)~normal;

            // Substitute 1 for l, avoiding infinity.
            for (short i = 0; i < N; i++) {
                short pos = (short)(K+i);
                short one = i == 31 ? (short)1 : (short)0;

                t[pos] = (byte)(
                    (t[pos] & normal) |
                    (one & boundary)
                );
            }

            // Second native multiplication.
            xmul(Z);

            // T = (X-Gx)^2 * (Z+X+Gx)
            copy(T, X);
            sub(T, GX, (short)0);
            copy(U, T);
            mul(T, t, U);

            copy(U, Z);
            add(U, t, X);
            add(U, GX, (short)0);
            mul(T, t, U);

            // V = X^3 + aX + b + Gy^2
            copy(V, X);
            mul(V, t, X);
            mul(V, t, X);

            copy(U, X);
            mul(U, RailgunBabyJubJub.A, (short)0);

            add(V, t, U);
            add(V, RailgunBabyJubJub.B, (short)0);
            add(V, GY2, (short)0);

            sub(V, t, T);
            mul(V, INV, (short)0);

            // For k=l-1, select Y(-G).
            for (short i = 0; i < N; i++) {
                short pos = (short)(V+i);

                t[pos] = (byte)(
                    (t[pos] & normal) |
                    (NEG_GY[i] & boundary)
                );
            }

            out[outOff] = 4;

            Util.arrayCopyNonAtomic(
                t, X, out, (short)(outOff+1), N
            );

            Util.arrayCopyNonAtomic(
                t, V, out, (short)(outOff+33), N
            );

            return (short)65;

        } finally {
            try {
                key.clearKey();
            } finally {
                Util.arrayFillNonAtomic(
                    t, (short)0, (short)t.length, (byte)0
                );
            }
        }
    }
}
