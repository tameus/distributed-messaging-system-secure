package sd2526.trab.impl.rest.clients;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.MediaType;
import sd2526.trab.api.java.Result;
import sd2526.trab.api.rest.RestMessages;
import sd2526.trab.impl.api.rest.RestAdminMessages;
import sd2526.trab.impl.replication.ReplicatedOperation;
import sd2526.trab.impl.utils.SharedSecret;

public class RestReplicationClient extends RestClient {

    public RestReplicationClient(String serverURI) {
        super(serverURI, RestMessages.PATH);
    }

    public Result<Void> replicateOperation(ReplicatedOperation op) {
        return super.reTry(() -> doReplicateOperation(op));
    }

    private Result<Void> doReplicateOperation(ReplicatedOperation op) {
        return super.toJavaResult(
            target.path(RestAdminMessages.ADMIN + RestAdminMessages.REP)
                  .request()
                  .header(SharedSecret.HEADER, SharedSecret.VALUE)
                  .post(Entity.entity(op, MediaType.APPLICATION_JSON))
        );
    }
}
