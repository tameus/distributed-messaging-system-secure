package sd2526.trab.impl.rest.servers;

import java.net.URI;
import java.util.List;

import jakarta.inject.Singleton;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.Provider;

import sd2526.trab.api.Message;
import sd2526.trab.impl.api.java.AdminMessages;
import sd2526.trab.impl.replication.ReplicatedOperation;
import sd2526.trab.impl.replication.ReplicatedOperation.Type;
import sd2526.trab.impl.replication.ReplicationManager;
import sd2526.trab.impl.replication.VersionHeaderHandler;
import sd2526.trab.impl.utils.SyncPoint;

@Provider
@Singleton
public class RestReplicatedMessagesResource extends RestMessagesResource {

    @Context
    UriInfo uriInfo;

    private static ReplicationManager rm() {
        return ReplicationManager.getInstance();
    }

    private static void updateVersion() {
        VersionHeaderHandler.version.set(SyncPoint.getSyncPoint().getVersion());
    }

    @Override
    public synchronized String postMessage(String pwd, Message msg) {
        ReplicationManager rm = rm();
        if (!rm.isPrimary())
            redirectToPrimary(rm);

        long sid = rm.assignSid();
        String resultId = super.postMessage(pwd, msg);

        ReplicatedOperation op = new ReplicatedOperation();
        op.setType(Type.POST_MESSAGE);
        op.setSid(sid);
        op.setMessage(msg);
        op.setResultId(resultId);

        rm.recordAndReplicate(op);
        updateVersion();
        return resultId;
    }

    @Override
    public synchronized void deleteMessage(String name, String mid, String pwd) {
        ReplicationManager rm = rm();
        if (!rm.isPrimary())
            redirectToPrimary(rm);

        long sid = rm.assignSid();
        super.deleteMessage(name, mid, pwd);

        ReplicatedOperation op = new ReplicatedOperation();
        op.setType(Type.DELETE_MESSAGE);
        op.setSid(sid);
        op.setMid(mid);
        op.setSenderAddress(name);

        rm.recordAndReplicate(op);
        updateVersion();
    }

    @Override
    public synchronized void removeFromUserInbox(String name, String mid, String pwd) {
        ReplicationManager rm = rm();
        if (!rm.isPrimary())
            redirectToPrimary(rm);

        long sid = rm.assignSid();
        super.removeFromUserInbox(name, mid, pwd);

        ReplicatedOperation op = new ReplicatedOperation();
        op.setType(Type.REMOVE_FROM_INBOX);
        op.setSid(sid);
        op.setMid(mid);
        op.setSenderAddress(name);

        rm.recordAndReplicate(op);
        updateVersion();
    }

    @Override
    public Message getMessage(String name, String mid, String pwd) {
        Long v = VersionHeaderHandler.version.get();
        if (v != null)
            SyncPoint.getSyncPoint().waitForVersion(v);
        Message result = super.getMessage(name, mid, pwd);
        updateVersion();
        return result;
    }

    @Override
    public List<String> getMessages(String name, String pwd, String query) {
        Long v = VersionHeaderHandler.version.get();
        if (v != null)
            SyncPoint.getSyncPoint().waitForVersion(v);
        List<String> result = super.getMessages(name, pwd, query);
        updateVersion();
        return result;
    }

    @Override
    public synchronized void remotePostMessage(Message msg) {
        ReplicationManager rm = rm();
        if (!rm.isPrimary())
            redirectToPrimary(rm);

        String originDomain = null;
        long originSid = 0;
        if (msg.getId() != null) {
            String[] parts = msg.getId().split("\\+");
            if (parts.length == 2) {
                originDomain = parts[0];
                try { originSid = Long.parseLong(parts[1]); } catch (NumberFormatException e) {}
            }
        }

        if (originDomain != null && !rm.checkAndUpdateMaxSid(originDomain, originSid))
            return;

        long sid = rm.assignSid();
        super.remotePostMessage(msg);

        ReplicatedOperation op = new ReplicatedOperation();
        op.setType(Type.REMOTE_POST_MESSAGE);
        op.setSid(sid);
        op.setMessage(msg);
        op.setOriginDomain(originDomain);
        op.setOriginSid(originSid);

        rm.recordAndReplicate(op);
        updateVersion();
    }

    @Override
    public synchronized void remoteDeleteMessage(String mid) {
        ReplicationManager rm = rm();
        if (!rm.isPrimary())
            redirectToPrimary(rm);

        long sid = rm.assignSid();
        super.remoteDeleteMessage(mid);

        ReplicatedOperation op = new ReplicatedOperation();
        op.setType(Type.REMOTE_DELETE_MESSAGE);
        op.setSid(sid);
        op.setMid(mid);

        rm.recordAndReplicate(op);
        updateVersion();
    }

    @Override
    public synchronized void remoteDeleteUserInbox(String name) {
        ReplicationManager rm = rm();
        if (!rm.isPrimary())
            redirectToPrimary(rm);

        long sid = rm.assignSid();
        super.remoteDeleteUserInbox(name);

        ReplicatedOperation op = new ReplicatedOperation();
        op.setType(Type.REMOVE_USER_INBOX);
        op.setSid(sid);
        op.setSenderAddress(name);

        rm.recordAndReplicate(op);
        updateVersion();
    }

    @Override
    public void replicateOperation(ReplicatedOperation op) {
        AdminMessages adm = (AdminMessages) impl();
        switch (op.getType()) {
            case POST_MESSAGE -> adm.remotePostMessage(op.getMessage());
            case DELETE_MESSAGE -> adm.remoteDeleteMessage(op.getMid());
            case REMOTE_POST_MESSAGE -> {
                if (ReplicationManager.getInstance().checkAndUpdateMaxSid(op.getOriginDomain(), op.getOriginSid()))
                    adm.remotePostMessage(op.getMessage());
            }
            case REMOTE_DELETE_MESSAGE -> adm.remoteDeleteMessage(op.getMid());
            case REMOVE_FROM_INBOX -> adm.removeFromInboxDirect(op.getSenderAddress(), op.getMid());
            case REMOVE_USER_INBOX -> adm.remoteDeleteUserInbox(op.getSenderAddress());
        }
        ReplicationManager.getInstance().applyOperation(op);
    }

    private void redirectToPrimary(ReplicationManager rm) {
        String primaryURI = rm.getPrimaryURI();
        if (primaryURI == null || primaryURI.isEmpty())
            throw new WebApplicationException(Status.SERVICE_UNAVAILABLE);
        try {
            URI base = URI.create(primaryURI);
            URI requestUri = uriInfo.getRequestUri();
            URI redirect = new URI(base.getScheme(), base.getAuthority(),
                    requestUri.getPath(), requestUri.getQuery(), null);
            throw new WebApplicationException(Response.temporaryRedirect(redirect).build());
        } catch (WebApplicationException e) {
            throw e;
        } catch (Exception e) {
            throw new WebApplicationException(Status.INTERNAL_SERVER_ERROR);
        }
    }
}