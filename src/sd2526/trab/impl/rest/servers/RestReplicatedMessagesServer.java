package sd2526.trab.impl.rest.servers;

import java.util.logging.Logger;

import org.glassfish.jersey.server.ResourceConfig;

import sd2526.trab.api.java.Messages;
import sd2526.trab.impl.replication.ReplicationManager;
import sd2526.trab.impl.replication.VersionHeaderHandler;
import sd2526.trab.impl.utils.IP;
import sd2526.trab.impl.utils.SharedSecret;

public class RestReplicatedMessagesServer extends AbstractRestServer {
    public static final int PORT = 6789;

    private static Logger Log = Logger.getLogger(RestReplicatedMessagesServer.class.getName());

    RestReplicatedMessagesServer() {
        super(Log, Messages.SERVICE_NAME, PORT);
    }

    @Override
    void registerResources(ResourceConfig config) {
        //inicializa o ReplicationManager com o endereco do Zookeeper e o URI deste servidor e o dominio
        ReplicationManager.initialize(zkAddr, serverURI, Messages.SERVICE_NAME + "." + IP.domain());
        //registerInstances garante inicializacao imediata (nao so no primeiro pedido)
        config.registerInstances(new RestReplicatedMessagesResource());
        config.register(new VersionHeaderHandler());
        config.register(AdminSecretFilter.class);
    }

    public static void main(String[] args) {
        SharedSecret.init(args);
        for (int i = 0; i < args.length; i++) {
            if ("-secret".equals(args[i])) { i++; continue; }
            zkAddr = args[i]; break;
        }
        new RestReplicatedMessagesServer().start();
    }

    //endereco do Zookeeper: pode ser passado como arg ou usa o default do Docker
    private static String zkAddr = "kafka:2181";
}