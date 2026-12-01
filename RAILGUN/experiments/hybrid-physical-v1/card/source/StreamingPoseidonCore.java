
package im.status.keycard;

import javacard.framework.*;
import javacard.security.MessageDigest;

final class StreamingPoseidonCore {

    private final byte[] batchAccumulator;
    private final byte[] batchStateSum;
    private final byte[] batchX0Square;



    private static final byte[] FIELD = {
        (byte)0x30,(byte)0x64,(byte)0x4e,(byte)0x72,(byte)0xe1,(byte)0x31,(byte)0xa0,(byte)0x29,(byte)0xb8,(byte)0x50,(byte)0x45,(byte)0xb6,(byte)0x81,(byte)0x81,(byte)0x58,(byte)0x5d,(byte)0x28,(byte)0x33,(byte)0xe8,(byte)0x48,(byte)0x79,(byte)0xb9,(byte)0x70,(byte)0x91,(byte)0x43,(byte)0xe1,(byte)0xf5,(byte)0x93,(byte)0xf0,(byte)0x00,(byte)0x00,(byte)0x01
    };

    private static final byte[] ROOT = {
        (byte)0x4C,(byte)0x56,(byte)0x55,(byte)0x59,(byte)0xA3,(byte)0xD0,(byte)0xEA,(byte)0xBD,(byte)0x51,(byte)0xC8,(byte)0x22,(byte)0x37,(byte)0x36,(byte)0x15,(byte)0x2F,(byte)0x94,(byte)0x39,(byte)0x4C,(byte)0x6D,(byte)0xF2,(byte)0x82,(byte)0x25,(byte)0xBE,(byte)0x50,(byte)0xA8,(byte)0xE1,(byte)0xD2,(byte)0x55,(byte)0x96,(byte)0x53,(byte)0x81,(byte)0xC7
    };

    private final Bn254UnifiedMath math;

    private final MessageDigest digest;

    private final byte[] packet;
    private final byte[] state;
    private final byte[] next;
    private final byte[] work;
    private final byte[] operand;
    private final byte[] expected;
    private final byte[] actual;

    // active, round, loaded-length (big endian).
    private final byte[] meta;

    StreamingPoseidonCore() {

        math = new Bn254UnifiedMath();

        digest = MessageDigest.getInstance(
            MessageDigest.ALG_SHA_256,false
        );

        packet = new byte[1761];
        state = transientBytes((short)192);
        next = transientBytes((short)192);
        work = transientBytes((short)32);
        operand = transientBytes((short)32);
        expected = transientBytes((short)32);
        actual = transientBytes((short)32);
        meta = transientBytes((short)4);

        batchAccumulator=transientBytes((short)64);
        batchStateSum=transientBytes((short)64);
        batchX0Square=transientBytes((short)64);



        
    }

    private static byte[] transientBytes(short n) {
        return JCSystem.makeTransientByteArray(
            n,JCSystem.CLEAR_ON_DESELECT
        );
    }



    private void invalidate() {

        Util.arrayFillNonAtomic(
            meta,(short)0,(short)4,(byte)0
        );

        Util.arrayFillNonAtomic(
            state,(short)0,(short)192,(byte)0
        );

        Util.arrayFillNonAtomic(
            next,(short)0,(short)192,(byte)0
        );

        Util.arrayFillNonAtomic(
            expected,(short)0,(short)32,(byte)0
        );
    }

    private static boolean canonical(
        byte[] a,short off
    ) {
        for (short i=0;i<32;i++) {

            short x=(short)(a[(short)(off+i)]&255);
            short y=(short)(FIELD[i]&255);

            if (x<y) return true;
            if (x>y) return false;
        }

        return false;
    }

    private static void add(
        byte[] a,short ao,
        byte[] b,short bo
    ) {
        short carry=0;

        for (short i=31;i>=0;i--) {

            short z=(short)(
                (a[(short)(ao+i)]&255)
                +(b[(short)(bo+i)]&255)
                +carry
            );

            a[(short)(ao+i)]=(byte)z;
            carry=(short)(z>>>8);
        }

        if (carry!=0)
            ISOException.throwIt((short)0x6F01);

        if (!canonical(a,ao)) {

            short borrow=0;

            for (short i=31;i>=0;i--) {

                short z=(short)(
                    (a[(short)(ao+i)]&255)
                    -(FIELD[i]&255)
                    -borrow
                );

                a[(short)(ao+i)]=(byte)z;
                borrow=(short)(z<0?1:0);
            }
        }
    }

    private void product(
        short stateOffset,short coefficientOffset
    ) {
        Util.arrayCopyNonAtomic(
            state,stateOffset,work,
            (short)0,(short)32
        );

        Util.arrayCopyNonAtomic(
            packet,coefficientOffset,
            operand,(short)0,(short)32
        );

        math.modMul(
            work,(short)0,(short)32,
            operand,(short)0,(short)32,
            FIELD,(short)0,(short)32
        );
    }

    private void sbox(short off) {

        math.pow5Fast(
            state,off,work,(short)0
        );

        Util.arrayCopyNonAtomic(
            work,(short)0,state,off,(short)32
        );
    }



    private short recordLength() {

        short r=(short)(meta[1]&255);

        if (r<4 || r>=64)
            return (short)1761;

        return (short)961;
    }

    private void begin(byte[] b,short off,short length) {

        invalidate();

        if (length!=160)
            ISOException.throwIt((short)0x6700);



        for (short i=0;i<5;i++) {

            if (!canonical(
                b,(short)(off+i*32)
            ))
                ISOException.throwIt((short)0x6A80);
        }

        Util.arrayCopyNonAtomic(
            b,off,state,(short)32,(short)160
        );

        Util.arrayCopyNonAtomic(
            ROOT,(short)0,expected,
            (short)0,(short)32
        );

        meta[0]=1;
    }

    private void chunk(byte[] b,short start,short len) {

        

        if (len<3)
            ISOException.throwIt((short)0x6700);



        short off=Util.getShort(b,start);
        short n=(short)(len-2);

        short loaded=Util.getShort(meta,(short)2);

        if (off!=loaded || off<0 ||
            off>(short)(recordLength()-n))
            ISOException.throwIt((short)0x6A86);

        Util.arrayCopyNonAtomic(
            b,(short)(start+2),
            packet,off,n
        );

        Util.setShort(
            meta,(short)2,(short)(off+n)
        );
    }

    private void execute() {

        short r=(short)(meta[1]&255);
        short length=recordLength();

        if (Util.getShort(meta,(short)2)!=length ||
            packet[0]!=meta[1])
            ISOException.throwIt((short)0x6985);

        digest.reset();

        digest.doFinal(
            packet,(short)0,length,
            actual,(short)0
        );

        if (Util.arrayCompare(
            actual,(short)0,expected,
            (short)0,(short)32
        )!=0)
            ISOException.throwIt((short)0x6A80);

        // No arithmetic is performed before verification.

        boolean full=r<4 || r>=64;

        for (short i=0;i<6;i++) {

            short off=(short)(i*32);

            add(state,off,packet,(short)(1+off));
        }

        for (short i=0;i<(full?6:1);i++)
            sbox((short)(i*32));

        

        short correctionBase=full
            ? (short)1345
            : (short)545;

        // 6 authenticated 64-byte corrections
        // must terminate immediately before next hash.

        if ((short)(correctionBase+384)
                !=(short)(length-32))
            ISOException.throwIt((short)0x6F02);

        try {

            Util.arrayFillNonAtomic(
                batchX0Square,(short)0,
                (short)64,(byte)0
            );

            math.batchSquareAdd(
                state,(short)0,
                null,(short)0,
                batchX0Square
            );

            Util.arrayCopyNonAtomic(
                batchX0Square,(short)0,
                batchStateSum,(short)0,
                (short)64
            );

            for (short i=1;i<6;i++) {

                math.batchSquareAdd(
                    state,(short)(i*32),
                    null,(short)0,
                    batchStateSum
                );
            }

            short coefficient=(short)193;

            for (short row=0;row<6;row++) {

                Util.arrayFillNonAtomic(
                    batchAccumulator,(short)0,
                    (short)64,(byte)0
                );

                if (full || row==0) {

                    for (short col=0;col<6;col++) {

                        math.batchSquareAdd(
                            state,(short)(col*32),
                            packet,coefficient,
                            batchAccumulator
                        );

                        coefficient=(
                            short)(coefficient+32);
                    }

                    math.batchSubtract(
                        batchAccumulator,
                        batchStateSum,(short)0
                    );

                } else {

                    math.batchSquareAdd(
                        state,(short)0,
                        packet,coefficient,
                        batchAccumulator
                    );

                    coefficient=(
                        short)(coefficient+32);

                    math.batchSubtract(
                        batchAccumulator,
                        batchX0Square,(short)0
                    );
                }

                math.batchSubtract(
                    batchAccumulator,
                    packet,
                    (short)(correctionBase+row*64)
                );

                short out=(short)(row*32);

                math.batchHalfReduce(
                    batchAccumulator,next,out
                );

                if (!full && row!=0) {
                    add(next,out,state,out);
                }

                math.batchRequireCanonical(next,out);
            }

            // Exact coefficient consumption remains
            // mandatory, now ending at corrections.

            if (coefficient!=correctionBase)
                ISOException.throwIt((short)0x6F02);

        } finally {
            clearBatchWorkspace();
        }

        Util.arrayCopyNonAtomic(
            next,(short)0,state,(short)0,(short)192
        );

        Util.arrayCopyNonAtomic(
            packet,(short)(length-32),
            expected,(short)0,(short)32
        );

        meta[1]++;
        Util.setShort(meta,(short)2,(short)0);

        if (meta[1]==68)
            meta[0]=2;

            }



    private static void checkBounds(
        byte[] b,short off,short len
    ) {
        if (b==null || off<0 || len<0 ||
            off>(short)(b.length-len))
            ISOException.throwIt((short)0x6700);
    }

    private void requireActive() {
        if (meta[0]!=1)
            ISOException.throwIt((short)0x6985);
    }

    void abort() {
        invalidate();

        // Host record storage is invalidated by transient metadata.

        Util.arrayFillNonAtomic(
            work,(short)0,(short)32,(byte)0
        );

        Util.arrayFillNonAtomic(
            operand,(short)0,(short)32,(byte)0
        );

        Util.arrayFillNonAtomic(
            actual,(short)0,(short)32,(byte)0
        );

        digest.reset();
    }

    void start(byte[] input,short offset) {
        try {
            abort();
            checkBounds(input,offset,(short)160);
            begin(input,offset,(short)160);
        } catch (RuntimeException e) {
            abort();
            throw e;
        }
    }

    void append(
        byte[] input,short offset,short length
    ) {
        try {
            requireActive();
            checkBounds(input,offset,length);

            if (length<3 || length>202)
                ISOException.throwIt((short)0x6700);

            chunk(input,offset,length);
        } catch (RuntimeException e) {
            abort();
            throw e;
        }
    }

    boolean advance() {
        try {
            requireActive();
            execute();
            return meta[0]==2;
        } catch (RuntimeException e) {
            abort();
            throw e;
        }
    }

    void finish(byte[] output,short offset) {
        try {
            if (meta[0]!=2 || meta[1]!=68)
                ISOException.throwIt((short)0x6985);

            checkBounds(output,offset,(short)32);

            for (short i=0;i<32;i++) {
                if (expected[i]!=0)
                    ISOException.throwIt((short)0x6A80);
            }

            // Consume the completed hash before returning.
            meta[0]=0;

            Util.arrayCopyNonAtomic(
                state,(short)0,output,offset,(short)32
            );
        } finally {
            abort();
        }
    }


    private void clearBatchWorkspace() {

        Util.arrayFillNonAtomic(
            batchAccumulator,(short)0,
            (short)64,(byte)0
        );

        Util.arrayFillNonAtomic(
            batchStateSum,(short)0,
            (short)64,(byte)0
        );

        Util.arrayFillNonAtomic(
            batchX0Square,(short)0,
            (short)64,(byte)0
        );
    }

}
