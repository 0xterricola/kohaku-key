
package zknox.kcsim;

import java.util.Arrays;
import java.util.HexFormat;
import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationTargetException;

import im.status.keycard.applet.Identifiers;
import im.status.keycard.io.CardChannel;
import im.status.keycard.io.APDUCommand;

final class ResearchAids {

    static final byte[] KEYCARD =
        HexFormat.of().parseHex("F0424E3338324201");

    static final byte[] IDENT =
        HexFormat.of().parseHex("F0424E3338324202");

    static CardChannel wrap(CardChannel delegate) {

        return (CardChannel) Proxy.newProxyInstance(
            CardChannel.class.getClassLoader(),
            new Class<?>[] { CardChannel.class },
            (proxy, method, args) -> {

                if (method.getName().equals("send")
                    && args != null
                    && args.length == 1
                    && args[0] instanceof APDUCommand) {

                    APDUCommand command =
                        (APDUCommand) args[0];

                    boolean select =
                        (command.getCla() & 255) == 0 &&
                        (command.getIns() & 255) == 0xA4 &&
                        (command.getP1() & 255) == 4 &&
                        (command.getP2() & 255) == 0;

                    if (select) {

                        byte[] data = command.getData();
                        byte[] target = null;
                        String label = null;

                        if (Arrays.equals(
                            data,
                            Identifiers.getKeycardInstanceAID()
                        )) {
                            target = KEYCARD;
                            label = "KEYCARD";
                        } else if (Arrays.equals(
                            data,
                            Identifiers.IDENT_INSTANCE_AID
                        )) {
                            target = IDENT;
                            label = "IDENT";
                        }

                        if (target != null) {

                            System.out.println(
                                "RESEARCH_SELECT: " + label
                            );

                            return delegate.send(
                                new APDUCommand(
                                    0, 0xA4, 4, 0,
                                    target.clone(), command.getNeedsLE()
                                )
                            );
                        }
                    }
                }

                try {
                    return method.invoke(delegate, args);
                } catch (InvocationTargetException error) {
                    throw error.getCause();
                }
            }
        );
    }
}
