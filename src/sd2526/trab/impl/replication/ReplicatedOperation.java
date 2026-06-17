package sd2526.trab.impl.replication;

import sd2526.trab.api.Message;

public class ReplicatedOperation {

    public enum Type {
        POST_MESSAGE, DELETE_MESSAGE, REMOTE_POST_MESSAGE, REMOTE_DELETE_MESSAGE, REMOVE_FROM_INBOX, REMOVE_USER_INBOX
    }

    private Type type;
    private long sid;
    // mid devolvido ao cliente (POST), null nos outros
    private String resultId;

    // para POST_MESSAGE / REMOTE_POST_MESSAGE
    private Message message;

    // para DELETE_MESSAGE / REMOTE_DELETE_MESSAGE
    private String mid;
    // para verificar se o sender tem permissao
    private String senderAddress;

    // REMOTE_*: deduplicação inter-domínio
    private String originDomain;
    private long originSid;

    public ReplicatedOperation() {
    }

    public Type getType() {
        return type;
    }

    public void setType(Type type) {
        this.type = type;
    }

    public long getSid() {
        return sid;
    }

    public void setSid(long sid) {
        this.sid = sid;
    }

    public String getResultId() {
        return resultId;
    }

    public void setResultId(String resultId) {
        this.resultId = resultId;
    }

    public Message getMessage() {
        return message;
    }

    public void setMessage(Message message) {
        this.message = message;
    }

    public String getMid() {
        return mid;
    }

    public void setMid(String mid) {
        this.mid = mid;
    }

    public String getSenderAddress() {
        return senderAddress;
    }

    public void setSenderAddress(String senderAddress) {
        this.senderAddress = senderAddress;
    }

    public String getOriginDomain() {
        return originDomain;
    }

    public void setOriginDomain(String originDomain) {
        this.originDomain = originDomain;
    }

    public long getOriginSid() {
        return originSid;
    }

    public void setOriginSid(long originSid) {
        this.originSid = originSid;
    }
}
