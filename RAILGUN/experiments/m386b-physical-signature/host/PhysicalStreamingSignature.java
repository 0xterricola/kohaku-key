// Portable adaptation of original harness SHA256 bb4808f69384181d64b08298e488576c8e0ba542f61cbd02db076ba8d28b4637.
// Changes: explicit hardware gate, selected reader, own public identity, console PIN.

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

public class PhysicalStreamingSignature {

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

        require(args.length==6 && args[5].equals("AUTHORIZE_SIGN"), "HARDWARE_AUTHORIZATION_REQUIRED");
        Security.addProvider(
            new BouncyCastleProvider()
        );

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

            long signingStart=System.nanoTime();

            System.out.println(
                "SIGNATURE_ATTEMPT: 1"
            );

            long started=System.nanoTime();

            APDUResponse commitment=
                secured.send(0xB2,EMPTY);

            expect("NONCE_COMMITMENT",
                   commitment,0x9000);

            byte[] R=commitment.getData();

            require(
                R.length==65 && R[0]==4,
                "COMMITMENT_ENCODING"
            );

            Files.write(
                work.resolve("commitment.bin"),R
            );

            System.out.printf(
                Locale.ROOT,
                "COMMITMENT_MS: %.2f%n",
                elapsed(started)
            );

            started=System.nanoTime();

            APDUResponse approval=
                secured.send(0xBB,message);

            expect(
                "MESSAGE_APPROVAL",approval,0x9000
            );

            empty(approval,"APPROVAL_RESPONSE");

            System.out.printf(
                Locale.ROOT,
                "APPROVAL_MS: %.2f%n",
                elapsed(started)
            );

            System.out.println(
                "CHALLENGE_BEGIN_B9: STARTED"
            );

            started=System.nanoTime();

            APDUResponse begin=
                secured.send(0xB9,beginPayload(message,R,expectedPublic));

            expect("CHALLENGE_BEGIN_B9",
                   begin,0x9000);

            empty(begin,"BEGIN_RESPONSE");

            System.out.printf(
                Locale.ROOT,
                "CHALLENGE_BEGIN_MS: %.2f%n",
                elapsed(started)
            );

            int uploads=0;
            int[] uploadStatusWords=new int[372];
            double uploadMs=0;
            double computeMs=0;

            byte[] signature=null;

            for (int r=0;r<68;r++) {

                byte[] record=Files.readAllBytes(
                    work.resolve("round-records")
                        .resolve(
                            String.format(
                                Locale.ROOT,
                                "%02d.bin",r
                            )
                        )
                );

                System.out.printf(
                    "ROUND_%02d: STARTED%n",r
                );

                for (int offset=0;
                     offset<record.length;) {

                    int n=Math.min(
                        200,record.length-offset
                    );

                    byte[] payload=new byte[n+2];

                    payload[0]=(byte)(offset>>8);
                    payload[1]=(byte)offset;

                    System.arraycopy(
                        record,offset,payload,2,n
                    );

                    started=System.nanoTime();

                    APDUResponse uploaded=
                        secured.send(0xB8,payload);

                    uploadMs+=elapsed(started);
                    require(uploads<uploadStatusWords.length,"UPLOAD_OVERFLOW");
                    uploadStatusWords[uploads]=uploaded.getSw();

                    require(
                        uploaded.getSw()==0x9000,
                        String.format(
                            Locale.ROOT,
                            "UPLOAD_%02d_OFFSET_%d_SW_%04X",
                            r,offset,uploaded.getSw()
                        )
                    );

                    empty(uploaded,"UPLOAD_RESPONSE");

                    offset+=n;
                    uploads++;
                }

                started=System.nanoTime();

                APDUResponse advanced=
                    secured.send(0xB7,EMPTY);

                double ms=elapsed(started);
                computeMs+=ms;

                require(
                    advanced.getSw()==0x9000,
                    String.format(
                        Locale.ROOT,
                        "ROUND_%02d_SW_%04X",
                        r,advanced.getSw()
                    )
                );

                System.out.printf("ROUND_%02d_SW: %04X%n",r,advanced.getSw());
                if (r<67) {

                    require(
                        advanced.getData().length==0,
                        "PREMATURE_SIGNATURE"
                    );

                } else {

                    signature=advanced.getData();

                    require(
                        signature.length==32,
                        "SIGNATURE_SCALAR_WIDTH"
                    );

                    Files.write(
                        work.resolve("signature-s.bin"),
                        signature
                    );
                }

                System.out.printf(
                    Locale.ROOT,
                    "ROUND_%02d_MS: %.2f%n",
                    r,ms
                );

                System.out.printf(
                    "ROUND_%02d: PASS%n",r
                );
            }

            require(
                signature!=null,
                "SIGNATURE_MISSING"
            );

            require(
                uploads==372,
                "UPLOAD_COUNT"
            );

            System.out.println(
                "AUTHENTICATED_ROUNDS_COMPLETED: 68"
            );

            System.out.println(
                "ROUND_UPLOAD_APDUS: "+uploads
            );

            System.out.printf(
                Locale.ROOT,
                "TOTAL_UPLOAD_MS: %.2f%n",uploadMs
            );

            System.out.printf(
                Locale.ROOT,
                "TOTAL_ROUND_COMPUTE_MS: %.2f%n",
                computeMs
            );

            System.out.printf(
                Locale.ROOT,
                "SIGNATURE_PROTOCOL_MS: %.2f%n",
                elapsed(signingStart)
            );
            for (int i=0;i<uploads;i++) {
                System.out.printf("UPLOAD_%03d_SW: %04X%n",i,uploadStatusWords[i]);
            }

            expect(
                "DUPLICATE_FINAL_ROUND_REJECTED",
                secured.send(0xB7,EMPTY),
                0x6985
            );

            APDUResponse after=
                secured.send(0xB1,EMPTY);

            expect("FINAL_PUBLIC_KEY_READ",
                   after,0x9000);

            require(
                Arrays.equals(
                    after.getData(),expectedPublic
                ),
                "FINAL_PUBLIC_KEY_CHANGED"
            );

            System.out.println(
                "PUBLIC_KEY_UNCHANGED: PASS"
            );

            System.out.println(
                "PHYSICAL_SIGNATURE_RETURNED: PASS"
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
                    "zknox.kcsim.PhysicalStreamingSignature"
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
