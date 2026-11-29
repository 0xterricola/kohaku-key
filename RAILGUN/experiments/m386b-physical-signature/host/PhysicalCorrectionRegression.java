// Portable adaptation of archived M3.86c.1 negative harness.

package zknox.kcsim;

import javax.smartcardio.*;
import java.io.*;
import java.nio.file.*;
import java.security.Security;
import java.util.*;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

import im.status.keycard.applet.KeycardCommandSet;
import im.status.keycard.applet.SecureChannelV2;
import im.status.keycard.desktop.PCSCCardChannel;
import im.status.keycard.io.APDUCommand;
import im.status.keycard.io.APDUResponse;

public class PhysicalCorrectionRegression {

    static final HexFormat HEX=HexFormat.of();
    static final byte[] EMPTY=new byte[0];

    static void require(boolean ok,String label) {
        if (!ok)
            throw new IllegalStateException(label);
    }

    static void expect(
        String label,
        APDUResponse response,
        int expected
    ) {
        System.out.printf(
            "%s_SW: %04X%n",
            label,response.getSw()
        );

        require(response.getSw()==expected,label);
    }

    interface Secured {
        APDUResponse send(int ins,byte[] data)
            throws Exception;
    }

    static void empty(
        APDUResponse response,String label
    ) {
        require(response.getData().length==0,label);
    }

    static double elapsed(long started) {
        return (System.nanoTime()-started)/1e6;
    }



    static byte[] beginPayload(
        byte[] message,
        byte[] R,
        byte[] A
    ) {

        require(message.length==32,"MESSAGE_WIDTH");

        java.math.BigInteger p =
            new java.math.BigInteger(
                "30644e72e131a029b85045b68181585d"+
                "2833e84879b9709143e1f593f0000001",
                16
            );

        java.math.BigInteger one =
            java.math.BigInteger.ONE;

        java.math.BigInteger shift =
            java.math.BigInteger.valueOf(168698)
            .multiply(
                java.math.BigInteger.valueOf(3)
                .modInverse(p)
            ).mod(p);

        java.math.BigInteger denominator=one;

        for (byte[] point:new byte[][]{R,A}) {

            require(
                point.length==65 && point[0]==4,
                "WITNESS_POINT_ENCODING"
            );

            java.math.BigInteger x =
                new java.math.BigInteger(
                    1,Arrays.copyOfRange(point,1,33)
                );

            java.math.BigInteger y =
                new java.math.BigInteger(
                    1,Arrays.copyOfRange(point,33,65)
                );

            require(
                x.compareTo(p)<0 &&
                y.compareTo(p)<0,
                "WITNESS_POINT_CANONICAL"
            );

            java.math.BigInteger u =
                x.subtract(shift).mod(p);

            denominator=denominator
                .multiply(y)
                .multiply(u.add(one))
                .mod(p);
        }

        require(
            denominator.signum()!=0,
            "WITNESS_ZERO_DENOMINATOR"
        );

        byte[] inverse =
            denominator.modInverse(p).toByteArray();

        byte[] result=Arrays.copyOf(message,64);

        int n=Math.min(inverse.length,32);

        System.arraycopy(
            inverse,inverse.length-n,
            result,64-n,n
        );

        return result;
    }

    static void run(String[] args) throws Exception {

        require(args.length==6 && args[5].equals("AUTHORIZE_NEGATIVE"),"HARDWARE_AUTHORIZATION_REQUIRED");
        Security.addProvider(new BouncyCastleProvider());
        Path work=Paths.get(args[0]);

        byte[] ca=Files.readAllBytes(
            Paths.get(args[1])
        );

        byte[] cert=Files.readAllBytes(
            Paths.get(args[2])
        );

        byte[] expectedPublic=Files.readAllBytes(
            Paths.get(args[3])
        );

        byte[] message=Files.readAllBytes(
            work.resolve("message.bin")
        );

        require(message.length==32,"MESSAGE_LENGTH");

        var terminals=TerminalFactory.getDefault()
            .terminals().list();

        var matched=terminals.stream().filter(t -> t.getName().equals(args[4])).toList();
        require(matched.size()==1,"READER_SELECTION");
        var terminal=matched.get(0);

        Card card=terminal.connect("*");

        try {

            card.beginExclusive();

            require(
                card.getProtocol().equals("T=1"),
                "T1_REQUIRED"
            );

            var raw=card.getBasicChannel();

            var selected=raw.transmit(
                new CommandAPDU(
                    0,0xA4,4,0,
                    HEX.parseHex("F0424E3338324202"),
                    256
                )
            );

            require(
                selected.getSW()==0x9000 &&
                Arrays.equals(selected.getData(),cert),
                "PHYSICAL_IDENTITY"
            );

            var channel=ResearchAids.wrap(
                new PCSCCardChannel(raw)
            );

            var cmd=new KeycardCommandSet(channel,ca);

            Secured secured=(ins,data) -> {

                APDUCommand apdu=
                    cmd.getSecureChannel()
                    .protectedCommand(
                        0x80,ins,0,0,data
                    );

                return cmd.getSecureChannel()
                    .transmit(channel,apdu);
            };

            expect("SIGNER_SELECT",
                   cmd.select(),0x9000);

            require(
                cmd.getApplicationInfo()
                    .isInitializedCard(),
                "SIGNER_NOT_INITIALIZED"
            );

            require(
                cmd.getSecureChannel()
                    instanceof SecureChannelV2,
                "SCV2_REQUIRED"
            );

            cmd.autoOpenSecureChannel();

            System.out.println(
                "AUTHENTICATED_SCV2: PASS"
            );

            expect(
                "PRE_PIN_COMMIT_REJECTED",
                secured.send(0xB2,EMPTY),
                0x6985
            );

            java.io.Console console=System.console();
            require(console!=null,"INTERACTIVE_CONSOLE_REQUIRED");
            char[] pin=console.readPassword("Development wallet PIN: ");
            require(pin!=null && new String(pin).matches("[0-9]{6}"),"PIN_FORMAT");
            try {
                expect("MAIN_PIN_VERIFICATION",cmd.verifyPIN(new String(pin)),0x9000);
            } finally {
                Arrays.fill(pin,'\0');
            }

            APDUResponse pub=
                secured.send(0xB1,EMPTY);

            expect("PUBLIC_KEY_READ",pub,0x9000);

            require(
                Arrays.equals(
                    pub.getData(),expectedPublic
                ),
                "PUBLIC_KEY_MISMATCH"
            );

            System.out.println(
                "PROVISIONED_PUBLIC_KEY: PASS"
            );

            
            int previousRounds=0;
            int revocations=0;
            int cases=0;

            for (int target:new int[]{0,4,67}) {

                String label=String.format(
                    "CORRECTION_%02d",target
                );

                System.out.println(label+": STARTED");

                APDUResponse testCommit=
                    secured.send(0xB2,EMPTY);

                expect(
                    label+"_COMMIT",
                    testCommit,0x9000
                );

                byte[] testR=testCommit.getData();

                require(
                    testR.length==65,
                    "COMMITMENT_WIDTH"
                );

                expect(
                    label+"_APPROVAL",
                    secured.send(0xBB,message),
                    0x9000
                );

                byte[] payload=beginPayload(
                    message,testR,expectedPublic
                );

                require(
                    payload.length==64,
                    "ACCELERATED_BEGIN_WIDTH"
                );

                expect(
                    label+"_BEGIN",
                    secured.send(0xB9,payload),
                    0x9000
                );

                for (int round=0;
                     round<=target;round++) {

                    byte[] record=
                        java.nio.file.Files.readAllBytes(
                            work.resolve("round-records").resolve(
                                String.format(
                                    java.util.Locale.ROOT,
                                    "%02d.bin",round
                                )
                            )
                        );

                    boolean full=round<4 || round>=64;

                    require(
                        record.length==(full?1761:961),
                        "RECORD_WIDTH"
                    );

                    if (round==target) {

                        // Corrupt a correction byte,
                        // leaving coefficients and chain intact.
                        record[record.length-33]^=1;
                    }

                    for (int off=0;
                         off<record.length;off+=200) {

                        int n=Math.min(
                            200,record.length-off
                        );

                        byte[] chunk=new byte[n+2];

                        chunk[0]=(byte)(off>>>8);
                        chunk[1]=(byte)off;

                        System.arraycopy(
                            record,off,chunk,2,n
                        );

                        APDUResponse upload=
                            secured.send(0xB8,chunk);

                        require(
                            upload.getSw()==0x9000 &&
                            upload.getData().length==0,
                            "CORRECTION_UPLOAD_FAILED"
                        );
                    }

                    APDUResponse advanced=
                        secured.send(0xB7,EMPTY);

                    if (round<target) {

                        require(
                            advanced.getSw()==0x9000 &&
                            advanced.getData().length==0,
                            "VALID_PREFIX_ROUND_FAILED"
                        );

                        previousRounds++;

                        System.out.printf(
                            "%s_PREFIX_%02d: PASS%n",
                            label,round
                        );

                    } else {

                        expect(
                            label+"_CORRUPTED_RECORD",
                            advanced,0x6A80
                        );

                        require(
                            advanced.getData().length==0,
                            "REJECTED_RECORD_RETURNED_DATA"
                        );
                    }
                }

                APDUResponse deniedBegin=
                    secured.send(0xB9,payload);

                expect(
                    label+"_BEGIN_REVOKED",
                    deniedBegin,0x6985
                );

                require(
                    deniedBegin.getData().length==0,
                    "REVOKED_BEGIN_DATA"
                );

                revocations++;

                APDUResponse deniedUpload=
                    secured.send(
                        0xB8,new byte[]{0,0,0}
                    );

                expect(
                    label+"_UPLOAD_REVOKED",
                    deniedUpload,0x6985
                );

                require(
                    deniedUpload.getData().length==0,
                    "REVOKED_UPLOAD_DATA"
                );

                revocations++;

                APDUResponse deniedAdvance=
                    secured.send(0xB7,EMPTY);

                expect(
                    label+"_ADVANCE_REVOKED",
                    deniedAdvance,0x6985
                );

                require(
                    deniedAdvance.getData().length==0,
                    "REVOKED_ADVANCE_DATA"
                );

                revocations++;

                APDUResponse currentPublic=
                    secured.send(0xB1,EMPTY);

                expect(
                    label+"_PUBLIC_KEY_READ",
                    currentPublic,0x9000
                );

                require(
                    java.util.Arrays.equals(
                        currentPublic.getData(),
                        expectedPublic
                    ),
                    "PUBLIC_KEY_CHANGED"
                );

                cases++;

                System.out.println(
                    label+"_SESSION_REVOKED: PASS"
                );

                System.out.println(
                    label+"_PUBLIC_KEY_UNCHANGED: PASS"
                );

                System.out.println(label+": PASS");
            }

            require(cases==3,"NEGATIVE_CASE_COUNT");
            require(revocations==9,"REVOCATION_COUNT");
            require(previousRounds==71,"PREFIX_ROUND_COUNT");

            APDUResponse recoveryCommit=
                secured.send(0xB2,EMPTY);

            expect(
                "RECOVERY_COMMIT",
                recoveryCommit,0x9000
            );

            expect(
                "RECOVERY_APPROVAL",
                secured.send(0xBB,message),
                0x9000
            );

            expect(
                "RECOVERY_BEGIN",
                secured.send(
                    0xB9,
                    beginPayload(
                        message,
                        recoveryCommit.getData(),
                        expectedPublic
                    )
                ),
                0x9000
            );

            APDUResponse finalPublic=
                secured.send(0xB1,EMPTY);

            expect(
                "RECOVERY_PUBLIC_KEY",
                finalPublic,0x9000
            );

            require(
                java.util.Arrays.equals(
                    finalPublic.getData(),
                    expectedPublic
                ),
                "FINAL_PUBLIC_KEY_CHANGED"
            );

            expect(
                "RECOVERY_SESSION_REVOKED",
                secured.send(0xB7,EMPTY),
                0x6985
            );

            System.out.println(
                "FRESH_SESSION_RECOVERY: PASS"
            );

            System.out.println(
                "CORRECTION_NEGATIVE_CASES: "+cases
            );

            System.out.println(
                "SESSION_REVOCATION_CHECKS: "+revocations
            );

            System.out.println(
                "VALID_PREFIX_ROUNDS: "+previousRounds
            );

            System.out.println(
                "COMPLETED_SIGNATURES: 0"
            );

            System.out.println(
                "PHYSICAL_CORRECTION_SECURITY: PASS"
            );

        } finally {

            try {
                card.endExclusive();
            } finally {
                card.disconnect(false);
            }
        }
    }

    public static void main(String[] args) {

        try {
            run(args);
        } catch (Exception e) {

            System.out.println(
                "EXCEPTION_CLASS: "+
                e.getClass().getName()
            );

            if (e instanceof IllegalStateException &&
                e.getMessage()!=null &&
                e.getMessage().matches("[A-Z0-9_]+")) {

                System.out.println(
                    "BLOCKED: "+e.getMessage()
                );
            }

            for (StackTraceElement frame:
                e.getStackTrace()) {

                if (frame.getClassName().startsWith(
                    "zknox.kcsim.PhysicalCorrectionRegression"
                )) {

                    System.out.println(
                        "HARNESS_FAILURE_LINE: "+
                        frame.getLineNumber()
                    );

                    break;
                }
            }

            System.exit(1);
        }
    }
}
