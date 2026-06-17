package sd2526.trab.impl.java.servers;

import static sd2526.trab.api.java.Result.error;
import static sd2526.trab.api.java.Result.ok;
import static sd2526.trab.api.java.Result.ErrorCode.BAD_REQUEST;
import static sd2526.trab.api.java.Result.ErrorCode.FORBIDDEN;
import static sd2526.trab.api.java.Result.ErrorCode.INTERNAL_ERROR;
import static sd2526.trab.api.java.Result.ErrorCode.NOT_FOUND;

import java.util.List;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import sd2526.trab.api.Message;
import sd2526.trab.api.User;
import sd2526.trab.api.java.Messages;
import sd2526.trab.api.java.Result;
import sd2526.trab.impl.api.java.AdminMessages;
import sd2526.trab.impl.java.clients.Clients;
import sd2526.trab.impl.utils.JSON;
import sd2526.trab.impl.zoho.Zoho;
import sd2526.trab.impl.zoho.msgs.ZohoEmailInfo;

public class ZohoMessages extends JavaBaseService implements Messages, AdminMessages {

    private static final int REMOTE_COMM_DEADLINE = 90000;

    private static Logger Log = Logger.getLogger(ZohoMessages.class.getName());

    final AtomicLong counter = new AtomicLong(0L);

    static ZohoMessages instance;

    private ZohoMessages() {
    }

    // singleton
    public static synchronized ZohoMessages getInstance() {
        if (instance == null)
            instance = new ZohoMessages();
        return instance;
    }

    // vai buscar o email
    private String findZohoEmailId(String mid) throws Exception {
        var emails = Zoho.getInstance().listInboxEmails();
        for (var email : emails) {
            if (mid.equals(email.subject()))
                return email.messageId();
        }
        return null;
    }

    // vai buscar a mensagem
    private Message findMessage(String mid) throws Exception {
        var zohoId = findZohoEmailId(mid);
        if (zohoId == null)
            return null;
        var content = Zoho.getInstance().getEmailContent(zohoId);
        return content != null ? JSON.decode(content, Message.class) : null;
    }

    // valida user
    private Result<User> getUser(String user, String pwd) {
        try {
            var name = user.split("@", 2)[0];
            return Clients.UsersClient.get().getUser(name, pwd);
        } catch (Exception x) {
            x.printStackTrace();
            return Result.error(INTERNAL_ERROR);
        }
    }

    @Override
    public Result<String> postMessage(String pwd, Message msg) {
        Log.info(() -> "postMessage : pwd = %s, msg = %s\n".formatted(pwd, msg));
        return getUser(msg.getSender(), pwd).thenWith(user -> doPost(user, msg));
    }

    private Result<String> doPost(User sender, Message msg) {
        try {
            msg.setId("%s+%04d".formatted(THIS_DOMAIN, counter.incrementAndGet()));
            msg.setSender("%s <%s@%s>".formatted(sender.getDisplayName(), sender.getName(), sender.getDomain()));

            var localAddresses = getLocalRecipientAddresses(msg);
            var remoteAddresses = getRemoteRecipientAddresses(msg);

            if (!localAddresses.isEmpty())
                Zoho.getInstance().sendEmail(msg.getId(), JSON.encode(msg));

            if (!remoteAddresses.isEmpty()) {
                var remoteTargets = remoteAddresses.stream().collect(
                        Collectors.groupingBy(super::getDomain, Collectors.toSet()));

                for (var e : remoteTargets.entrySet()) {
                    var domain = e.getKey();
                    var domainRecipients = e.getValue();

                    var res = super.reTry(() -> Clients.AdminMessagesClient.get(domain).remotePostMessage(msg),
                            REMOTE_COMM_DEADLINE);
                    if (res.error() == Result.ErrorCode.TIMEOUT) {
                        for (var address : domainRecipients)
                            Zoho.getInstance().sendEmail(msg.getId() + "." + address,
                                    JSON.encode(msg.cloneWithTimeout(address)));
                    }
                }
            }

            return ok(msg.getId());
        } catch (Exception x) {
            x.printStackTrace();
            return error(INTERNAL_ERROR);
        }
    }

    private List<String> getLocalRecipientAddresses(Message msg) {
        return msg.getDestination().stream().filter(super::isLocalAddress).toList();
    }

    private Set<String> getRemoteRecipientAddresses(Message msg) {
        return msg.getDestination().stream().filter(Predicate.not(super::isLocalAddress)).collect(Collectors.toSet());
    }

    @Override
    public Result<Message> getInboxMessage(String name, String mid, String pwd) {
        Log.info(() -> "getInboxMessage : name = %s, mid = %s, pwd = %s\n".formatted(name, mid, pwd));

        if (badParams(name, mid, pwd))
            return error(BAD_REQUEST);

        return getUser(name, pwd)
                .then(() -> {
                    try {
                        var msg = findMessage(mid);
                        return msg != null ? ok(msg) : error(NOT_FOUND);
                    } catch (Exception x) {
                        x.printStackTrace();
                        return error(INTERNAL_ERROR);
                    }
                });
    }

    @Override
    public Result<List<String>> getAllInboxMessages(String name, String pwd) {
        Log.info(() -> "getAllInboxMessages : name = %s, pwd = %s\n".formatted(name, pwd));

        return getUser(name, pwd)
                .then(() -> {
                    try {
                        var emails = Zoho.getInstance().listInboxEmails();
                        return ok(emails.stream().map(ZohoEmailInfo::subject).toList());
                    } catch (Exception x) {
                        x.printStackTrace();
                        return error(INTERNAL_ERROR);
                    }
                });
    }

    @Override
    public Result<List<String>> searchInbox(String name, String pwd, String query) {
        Log.info(() -> "searchInbox : name = %s, pwd = %s, query=%s\n".formatted(name, pwd, query));

        return getUser(name, pwd)
                .then(() -> {
                    try {
                        var emails = Zoho.getInstance().listInboxEmails();
                        var results = new ArrayList<String>();
                        for (var email : emails) {
                            var content = Zoho.getInstance().getEmailContent(email.messageId());
                            if (content != null) {
                                var msg = JSON.decode(content, Message.class);
                                if (msg.getSubject().toUpperCase().contains(query.toUpperCase())
                                        || msg.getContents().toUpperCase().contains(query.toUpperCase()))
                                    results.add(email.subject());
                            }
                        }
                        return ok(results);
                    } catch (Exception x) {
                        x.printStackTrace();
                        return error(INTERNAL_ERROR);
                    }
                });
    }

    @Override
    public Result<Void> removeInboxMessage(String name, String mid, String pwd) {
        Log.info(() -> "removeInboxMessage : name = %s, mid = %s, pwd = %s\n".formatted(name, mid, pwd));

        return getUser(name, pwd)
                .then(() -> {
                    try {
                        var zohoId = findZohoEmailId(mid);
                        if (zohoId == null)
                            return error(FORBIDDEN);
                        Zoho.getInstance().deleteEmail(zohoId);
                        return ok();
                    } catch (Exception x) {
                        x.printStackTrace();
                        return error(INTERNAL_ERROR);
                    }
                });
    }

    @Override
    public Result<Void> deleteMessage(String name, String mid, String pwd) {
        Log.info(() -> "deleteMessage : name = %s, mid = %s, pwd = %s\n".formatted(name, mid, pwd));

        return getUser(name, pwd)
                .then(() -> {
                    try {
                        var msg = findMessage(mid);
                        if (msg == null)
                            return error(FORBIDDEN);
                        return name.equals(super.getName(msg.senderAddress())) ? doDelete(msg) : error(FORBIDDEN);
                    } catch (Exception x) {
                        x.printStackTrace();
                        return error(INTERNAL_ERROR);
                    }
                });

    }

    private Result<Void> doDelete(Message msg) {
        var domains = msg.getDestination().stream()
                .map(r -> r.split("@")[1])
                .collect(Collectors.toSet());

        for (var domain : domains) {
            if (super.isLocalDomain(domain)) {
                try {
                    var zohoId = findZohoEmailId(msg.getId());
                    if (zohoId != null)
                        Zoho.getInstance().deleteEmail(zohoId);
                } catch (Exception x) {
                    x.printStackTrace();
                }
            } else {
                super.reTry(() -> Clients.AdminMessagesClient.get(domain).remoteDeleteMessage(msg.getId()),
                        REMOTE_COMM_DEADLINE);
            }
        }
        return ok();
    }

    @Override
    public Result<Void> remotePostMessage(Message msg) {
        Log.info(() -> "remotePostMessage : msg = %s\n".formatted(msg));

        try {
            Zoho.getInstance().sendEmail(msg.getId(), JSON.encode(msg));
            return ok();
        } catch (Exception x) {
            x.printStackTrace();
            return error(INTERNAL_ERROR);
        }
    }

    @Override
    public Result<Void> remoteDeleteMessage(String mid) {
        Log.info(() -> "remoteDeleteMessage : mid = %s\n".formatted(mid));

        try {
            var zohoId = findZohoEmailId(mid);
            if (zohoId != null)
                Zoho.getInstance().deleteEmail(zohoId);
            return ok();
        } catch (Exception x) {
            x.printStackTrace();
            return error(INTERNAL_ERROR);
        }
    }

    @Override
    public Result<Void> remoteDeleteUserInbox(String name) {
        Log.info(() -> "remoteDeleteUserInbox : name = %s\n".formatted(name));

        try {
            Zoho.getInstance().deleteAllEmails();
            return ok();
        } catch (Exception x) {
            x.printStackTrace();
            return error(INTERNAL_ERROR);
        }
    }

}
