package sd2526.trab.impl.rest.servers;

import java.util.logging.Logger;

import org.glassfish.jersey.server.ResourceConfig;

import sd2526.trab.api.java.Messages;
import sd2526.trab.impl.utils.SharedSecret;
import sd2526.trab.impl.zoho.Zoho;

public class RestZohoMessagesServer extends AbstractRestServer {
    public static final int PORT = 5678;

    private static Logger Log = Logger.getLogger(RestZohoMessagesServer.class.getName());

    RestZohoMessagesServer() {
        super(Log, Messages.SERVICE_NAME, PORT);
    }

    @Override
    void registerResources(ResourceConfig config) {
        config.register(RestZohoMessagesResource.class);
        config.register(AdminSecretFilter.class);
    }

    public static void main(String[] args) {
        SharedSecret.init(args);
        for (String arg : args) {
            if ("true".equals(arg)) {
                try {
                    Zoho.getInstance().deleteAllEmails();
                } catch (Exception x) {
                    x.printStackTrace();
                }
                break;
            }
        }
        new RestZohoMessagesServer().start();
    }
}
