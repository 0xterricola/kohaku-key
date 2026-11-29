package im.status.keycard;

import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.ECPrivateKey;
import javacard.security.KeyBuilder;
import javacard.security.KeyPair;
import javacard.security.RSAPublicKey;

/**
 * Blind two-move EdDSA signer on RailgunBabyJubJub (circomlib EdDSA-Poseidon compatible).
 *
 * The card never sees the message: the host computes c = Poseidon(R8, A, msg) mod l.
 *   COMMIT  : r uniform in [1, l-1] (rejection sampling), R = r.B8 (Weierstrass image), session armed
 *   RESPOND : S = r + c.s mod l, session disarmed and r invalidated before any computation
 * Only one session can be armed at a time (sequential blind Schnorr, see DECISIONS.md ADR-008).
 *
 * Variants, selected by P1 (see DECISIONS.md ADR-010 and ADR-011):
 *   modular : S = r + c.s mod l with keycard-math (software reduction mod l)
 *   integer : COMMIT also draws t (320 bits) and keeps r' = r + l.t; RESPOND returns S' = r' + c.s over the integers
 *             (products by the RSA squaring trick, no reduction on card); the host computes S = S' mod l
 *   chain   : RESPOND also opens the next session and appends its R (one APDU per signature)
 *
 * The secret scalar s is the circomlib pruned scalar. The card keeps s mod l and A = (s >> 3).B8.
 */
final class RailgunBjjSigner {
  static final byte INS_BJJ_LOAD_KEY = (byte) 0xB0;
  static final byte INS_BJJ_GET_PUBLIC = (byte) 0xB1;
  static final byte INS_BJJ_COMMIT = (byte) 0xB2;
  static final byte INS_BJJ_RESPOND = (byte) 0xB3;
  static final byte INS_BJJ_CALIBRATE = (byte) 0xB4;

  /** RESPOND P1 bit (modular): split s = s1 + m with a fresh m before multiplying by c. */
  static final byte P1_MASKED = (byte) 0x01;
  /** RESPOND P1 bit: compute the response once instead of twice (cost comparison only). */
  static final byte P1_SINGLE = (byte) 0x02;
  /** COMMIT and RESPOND P1 bit: integer response S' = r + l.t + c.s. */
  static final byte P1_INTEGER = (byte) 0x04;
  /** RESPOND P1 bit: open the next session and append its R to the response. */
  static final byte P1_CHAIN = (byte) 0x08;

  static final short SW_FAULT = (short) 0x6F0F;

  private static final byte ARMED_0 = (byte) 0xA5;
  private static final byte ARMED_MOD = (byte) 0x5A;

  private static final short SZ = RailgunBabyJubJub.SCALAR_SIZE;
  /** Integer response size: S' < 2^576. */

  /** Size of t for the integer response (320 bits: hides floor((r + c.s)/l) within 2^-69). */

  /** RSA-736 block used for exact squaring (no reduction below 2^735). */


  // crypto.scratch layout (176 bytes, transient)
  private static final short W_OFF = 0;    // working copy of r
  private static final short SK_OFF = 32;  // s mod l
  private static final short T1_OFF = 64;  // first computation of the response
  private static final short T2_OFF = 96;  // second computation of S (modular)
  private static final short T_OFF = 136;  // t (integer COMMIT)

  // APDU buffer temporaries (the command data stays at OFFSET_CDATA)
  private static final short M_OFF = 40;
  private static final short S1_OFF = 72;


  private final RailgunCrypto crypto;
  private final RailgunEC secp256k1;
  private final ECPrivateKey secretKey;
  private final byte[] publicKey;
  private final byte[] nonce;

  private final byte[] state;

  RailgunBjjSigner(RailgunCrypto crypto, RailgunEC secp256k1) {
    this.crypto = crypto;
    this.secp256k1 = secp256k1;
    secretKey = (ECPrivateKey) KeyBuilder.buildKey(KeyBuilder.TYPE_EC_FP_PRIVATE, RailgunBabyJubJub.KEY_SIZE, false);
    RailgunBabyJubJub.setCurveParameters(secretKey);
    publicKey = new byte[RailgunBabyJubJub.POINT_SIZE];
    nonce = JCSystem.makeTransientByteArray(SZ, JCSystem.CLEAR_ON_DESELECT);
    state = JCSystem.makeTransientByteArray((short) 2, JCSystem.CLEAR_ON_DESELECT);

    // Modular-only variant: RSA integer arithmetic disabled.
  }

  /** Invalidate pending nonce state on selection. */
  void onSelect() {
    discardSession();
  }

  /** Erases the RailgunBabyJubJub key (REMOVE KEY, factory reset). */
  void clear() {
    disarm();
    publicKey[0] = 0;
    secretKey.clearKey();
    RailgunBabyJubJub.setCurveParameters(secretKey);
  }


  boolean hasKey() {
    return publicKey[0] == (byte)0x04;
  }

  /**
   * Generate a fresh nonzero subgroup scalar a internally.
   * A = a.B8 and s = 8a mod l.
   *
   * No external scalar input.
   * Return only the public point.
   */
  short generateKey(byte[] buf) {
    if (hasKey()) {
      ISOException.throwIt(
        ISO7816.SW_CONDITIONS_NOT_SATISFIED
      );
    }

    byte[] t = crypto.scratch;
    disarm();

    try {
      do {
        crypto.random.generateData(t, W_OFF, SZ);
        t[W_OFF] &= (byte)0x07;
      } while (
        lessThan(t, W_OFF, RailgunBabyJubJub.R, (short)0) == 0 ||
        crypto.isZero256(t, W_OFF)
      );

      short length = secp256k1.multiplyBase(
        t, W_OFF, buf, ISO7816.OFFSET_CDATA
      );

      if (length != RailgunBabyJubJub.POINT_SIZE ||
          buf[ISO7816.OFFSET_CDATA] != (byte)0x04) {
        ISOException.throwIt(SW_FAULT);
      }

      // Derive s = 8a mod l with three modular doublings.
      // Use a separate operand region, not overlapping inputs.
      Util.arrayCopyNonAtomic(
        t, W_OFF, t, SK_OFF, SZ
      );

      for (short i = 0; i < (short)3; i++) {
        Util.arrayCopyNonAtomic(
          t, SK_OFF, t, T1_OFF, SZ
        );

        RailgunCrypto.modAddCanonical(
          crypto.bigMath,
          t, SK_OFF, SZ,
          t, T1_OFF, SZ,
          RailgunBabyJubJub.R, (short)0, SZ
        );
      }

      if (crypto.isZero256(t, SK_OFF)) {
        ISOException.throwIt(SW_FAULT);
      }

      secretKey.setS(t, SK_OFF, SZ);

      Util.arrayCopy(
        buf, ISO7816.OFFSET_CDATA,
        publicKey, (short)0,
        RailgunBabyJubJub.POINT_SIZE
      );

      return length;
    } finally {
      disarm();

      Util.arrayFillNonAtomic(
        t, (short)0, (short)128, (byte)0
      );

      Util.arrayFillNonAtomic(
        nonce, (short)0, SZ, (byte)0
      );

      if (!hasKey()) {
        secretKey.clearKey();
        RailgunBabyJubJub.setCurveParameters(secretKey);
      }
    }
  }

  short getPublic(byte[] buf) {
    requireKey();
    Util.arrayCopyNonAtomic(publicKey, (short) 0, buf, ISO7816.OFFSET_CDATA, RailgunBabyJubJub.POINT_SIZE);
    return RailgunBabyJubJub.POINT_SIZE;
  }

  /** COMMIT (P1 = 0 or P1_INTEGER): returns R = r.B8 (65 bytes). A new COMMIT destroys any pending session. */

  short commit(byte[] buf) {
    requireKey();
    byte p1 = buf[ISO7816.OFFSET_P1];
    if (p1 != 0 || buf[ISO7816.OFFSET_P2] != 0) {
      ISOException.throwIt(ISO7816.SW_WRONG_P1P2);
    }
    return openSession(buf, ISO7816.OFFSET_CDATA);
  }


  /** Draws r (and r' = r + l.t in integer mode), writes R at buf[outOff] and arms the session. */

  private short openSession(byte[] buf, short outOff) {
    disarm();

    do {
      crypto.random.generateData(nonce, (short)0, SZ);
      nonce[0] &= (byte)0x07;
    } while (
      lessThan(nonce, (short)0, RailgunBabyJubJub.R, (short)0) == 0
      || crypto.isZero256(nonce, (short)0)
    );

    try {
      short len = secp256k1.multiplyBase(
        nonce, (short)0, buf, outOff
      );

      if (len != RailgunBabyJubJub.POINT_SIZE ||
          buf[outOff] != (byte)0x04) {
        ISOException.throwIt(SW_FAULT);
      }

      state[0] = ARMED_0;
      state[1] = ARMED_MOD;
      return len;

    } catch (RuntimeException e) {
      discardSession();
      throw e;
    }
  }


  /** RESPOND: data = c (32 bytes, big-endian, c < l). Returns S (32 bytes) or S' (72 bytes), then R if chained. */

  private short respond(byte[] buf) {
    checkLc(buf, SZ);
    byte p1 = buf[ISO7816.OFFSET_P1];
    boolean masked = (p1 & P1_MASKED) != 0;

    if ((p1 & P1_INTEGER) != 0 ||
        (p1 & (byte)0xF0) != 0 ||
        buf[ISO7816.OFFSET_P2] != 0) {
      ISOException.throwIt(ISO7816.SW_WRONG_P1P2);
    }

    byte[] t = crypto.scratch;

    if (state[0] != ARMED_0 || state[1] != ARMED_MOD) {
      ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
    }

    disarm();

    Util.arrayCopyNonAtomic(nonce, (short)0, t, W_OFF, SZ);
    invalidateNonce();

    if (crypto.isZero256(t, W_OFF) ||
        lessThan(buf, ISO7816.OFFSET_CDATA,
                 RailgunBabyJubJub.R, (short)0) == 0) {
      Util.arrayFillNonAtomic(t, W_OFF, SZ, (byte)0);
      ISOException.throwIt(ISO7816.SW_WRONG_DATA);
    }

    secretKey.getS(t, SK_OFF);

    short resLen = respondModular(
      buf, t, masked, (p1 & P1_SINGLE) == 0
    );

    if ((p1 & P1_CHAIN) != 0) {
      short rLen = openSession(
        buf, (short)(ISO7816.OFFSET_CDATA + resLen)
      );
      Util.arrayCopyNonAtomic(
        t, T1_OFF, buf, ISO7816.OFFSET_CDATA, resLen
      );
      Util.arrayFillNonAtomic(t, T1_OFF, resLen, (byte)0);
      return (short)(resLen + rLen);
    }

    Util.arrayCopyNonAtomic(
      t, T1_OFF, buf, ISO7816.OFFSET_CDATA, resLen
    );
    Util.arrayFillNonAtomic(t, T1_OFF, resLen, (byte)0);
    return resLen;
  }


  /** S = r + c.s mod l into t[T1_OFF], computed twice unless single. */
  private short respondModular(byte[] buf, byte[] t, boolean masked, boolean twice) {
    computeS(buf, t, T1_OFF, masked);
    if (twice) {
      computeS(buf, t, T2_OFF, masked);
    } else {
      Util.arrayCopyNonAtomic(t, T1_OFF, t, T2_OFF, SZ);
    }
    Util.arrayFillNonAtomic(t, W_OFF, (short) (2 * SZ), (byte) 0);
    if (Util.arrayCompare(t, T1_OFF, t, T2_OFF, SZ) != 0) {
      Util.arrayFillNonAtomic(t, T1_OFF, (short) (2 * SZ), (byte) 0);
      ISOException.throwIt(SW_FAULT);
    }
    Util.arrayFillNonAtomic(t, T2_OFF, SZ, (byte) 0);
    return SZ;
  }

  /** t[dst] = r + c.s mod l, with c at buf[OFFSET_CDATA], r at t[W_OFF], s at t[SK_OFF]. */
  private void computeS(byte[] buf, byte[] t, short dst, boolean masked) {
    Util.arrayCopyNonAtomic(buf, ISO7816.OFFSET_CDATA, t, dst, SZ);
    if (!masked) {
      crypto.bigMath.modMul(t, dst, SZ, t, SK_OFF, SZ, RailgunBabyJubJub.R, (short) 0, SZ);
    } else {
      // s = s1 + m with m fresh (m < 2^250 < l): c.s = c.s1 + c.m
      crypto.random.generateData(buf, M_OFF, SZ);
      buf[M_OFF] &= (byte) 0x03;
      Util.arrayCopyNonAtomic(t, SK_OFF, buf, S1_OFF, SZ);
      crypto.bigMath.modSub(buf, S1_OFF, SZ, buf, M_OFF, SZ, RailgunBabyJubJub.R, (short) 0, SZ);
      crypto.bigMath.modMul(t, dst, SZ, buf, S1_OFF, SZ, RailgunBabyJubJub.R, (short) 0, SZ);
      Util.arrayCopyNonAtomic(buf, ISO7816.OFFSET_CDATA, buf, S1_OFF, SZ);
      crypto.bigMath.modMul(buf, S1_OFF, SZ, buf, M_OFF, SZ, RailgunBabyJubJub.R, (short) 0, SZ);
      RailgunCrypto.modAddCanonical(crypto.bigMath, t, dst, SZ, buf, S1_OFF, SZ, RailgunBabyJubJub.R, (short) 0, SZ);
      Util.arrayFillNonAtomic(buf, M_OFF, (short) (2 * SZ), (byte) 0);
    }
    RailgunCrypto.modAddCanonical(crypto.bigMath, t, dst, SZ, t, W_OFF, SZ, RailgunBabyJubJub.R, (short) 0, SZ);
  }

  /**
   * S' = r' + c.s over the integers into t[T1_OFF] (r' was moved there by respond), computed twice unless single.
   * c.s = ((c + s)^2 - c^2 - s^2) / 2 with three exact RSA-736 squarings.
   */


  /** X = c.s (exact), with c at buf[OFFSET_CDATA] and s at t[SK_OFF]; Y is scratch space. */


  /**
   * CALIBRATE: runs P1P2 iterations of a fixed loop body. On a real card, the slope of the APDU time against the
   * iteration count, divided by the bytecodes per iteration reported by the profiler, gives the cost of a bytecode.
   */
  private short calibrate(byte[] buf) {
    short n = Util.getShort(buf, ISO7816.OFFSET_P1);
    byte[] t = crypto.scratch;
    short acc = 0;
    for (short i = 0; i < n; i++) {
      acc = (short) (acc + t[(short) (i & 0x1F)]);
    }
    buf[ISO7816.OFFSET_CDATA] = (byte) acc;
    return 1;
  }


  // Simulator integration: recompute R from the stored nonce,
  // and obtain A from internal public-key storage.
  void writeInternalChallengePoints(byte[] buf) {
    requireKey();
    if (state[0] != ARMED_0 || state[1] != ARMED_MOD) {
      ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
    }

    short len = secp256k1.multiplyBase(
      nonce, (short)0, buf, ISO7816.OFFSET_CDATA
    );

    if (len != RailgunBabyJubJub.POINT_SIZE) {
      ISOException.throwIt(SW_FAULT);
    }

    Util.arrayCopyNonAtomic(
      publicKey, (short)0, buf, (short)70,
      RailgunBabyJubJub.POINT_SIZE
    );
  }

  short respondToInternalChallenge(byte[] buf) {
    return respond(buf);
  }

  void discardSession() {
    disarm();

    Util.arrayFillNonAtomic(
      nonce, (short)0, SZ, (byte)0
    );

  }

  void abortSession() {
    disarm();
    invalidateNonce();
  }

  private void disarm() {
    state[0] = 0;
    state[1] = 0;
  }

  /** Erase the consumed nonce from transient storage. */
  private void invalidateNonce() {
    Util.arrayFillNonAtomic(
      nonce, (short)0, SZ, (byte)0
    );
  }

  private void requireKey() {
    if (publicKey[0] != (byte) 0x04) {
      ISOException.throwIt(ISO7816.SW_CONDITIONS_NOT_SATISFIED);
    }
  }

  private static void checkLc(byte[] buf, short expected) {
    if ((short) (buf[ISO7816.OFFSET_LC] & 0xFF) != expected) {
      ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
    }
  }





  /** Adds b (bLen bytes) to the last win bytes of the RSA-size block at a[aOff]; carry out of the window dropped. */


  /** Subtracts b (bLen bytes) from the last win bytes of the RSA-size block at a[aOff]; borrow out dropped. */


  /** In-place logical right shift by 1 of a len-byte big-endian number. */
  private static void shiftRight1(byte[] a, short off, short len) {
    for (short i = (short) (len - 1); i > 0; i--) {
      a[(short) (off + i)] = (byte) (((a[(short) (off + i)] & 0xFF) >>> 1) | ((a[(short) (off + i - 1)] & 0x01) << 7));
    }
    a[off] = (byte) ((a[off] & 0xFF) >>> 1);
  }

  /** Constant-time unsigned comparison of two 256-bit big-endian numbers: 1 if a < b, else 0. */
  private static short lessThan(byte[] a, short aOff, byte[] b, short bOff) {
    short borrow = 0;
    for (short i = (short) (SZ - 1); i >= 0; i--) {
      short d = (short) ((short) (a[(short) (aOff + i)] & 0xFF) - (short) (b[(short) (bOff + i)] & 0xFF) - borrow);
      borrow = (short) ((short) (d >> 8) & 1);
    }
    return borrow;
  }

  /** In-place logical right shift by 3 of a 256-bit big-endian number. */
  private static void shiftRight3(byte[] a, short off) {
    for (short i = (short) (SZ - 1); i > 0; i--) {
      a[(short) (off + i)] = (byte) (((a[(short) (off + i)] & 0xFF) >>> 3) | ((a[(short) (off + i - 1)] & 0x07) << 5));
    }
    a[off] = (byte) ((a[off] & 0xFF) >>> 3);
  }
}
