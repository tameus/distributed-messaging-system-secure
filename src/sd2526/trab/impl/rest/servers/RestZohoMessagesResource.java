package sd2526.trab.impl.rest.servers;
import jakarta.inject.Singleton;
import sd2526.trab.api.java.Messages;
import sd2526.trab.impl.java.servers.ZohoMessages;

@Singleton
public class RestZohoMessagesResource extends RestMessagesResource {

    @Override
    synchronized Messages impl() {
        if (impl == null)
            impl = ZohoMessages.getInstance();
        return impl;
    }
}