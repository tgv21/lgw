package com.lgw.backend.core;

import com.lgw.backend.core.protocol.CoreCommand;
import java.io.IOException;

/** Sends commands to the core. In production: {@link CoreSocketClient#send(Object)}. */
@FunctionalInterface
public interface CoreCommandSender {

    void send(CoreCommand command) throws IOException;
}
