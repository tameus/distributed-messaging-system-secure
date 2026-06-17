package sd2526.trab.impl.zoho;

import java.util.List;
import java.util.Map;

import com.github.scribejava.core.model.OAuth2AccessToken;
import com.github.scribejava.core.model.OAuthRequest;
import com.github.scribejava.core.model.Response;
import com.github.scribejava.core.model.Verb;
import com.github.scribejava.core.oauth.OAuth20Service;

import sd2526.trab.impl.zoho.msgs.ZohoAccount;
import sd2526.trab.impl.zoho.msgs.ZohoAccountReply;
import sd2526.trab.impl.zoho.msgs.ZohoContentReply;
import sd2526.trab.impl.zoho.msgs.ZohoEmailInfo;
import sd2526.trab.impl.zoho.msgs.ZohoEmailInfoReply;
import sd2526.trab.impl.zoho.msgs.ZohoFolder;
import sd2526.trab.impl.zoho.msgs.ZohoFolderReply;
import sd2526.trab.impl.utils.JSON;

public class Zoho {
    static final String MAIL_API_BASE = "https://mail.zoho.eu/api";

    static final String CLIENT_ID = "1000.EHP30AMSJYSD92ETCVXVKPQLIWBTTX";
    static final String CLIENT_SECRET = "903e25607d0ed3845b1f5578ee195a951019d140fc";
    static final String REFRESH_TOKEN = "1000.ab799406bd17762c88d544d5b5c61dbd.90557d0255366519c259da6824242426";

    private static final String SLASH = "/";
    private static final String ACCOUNTS = "/accounts";
    private static final String FOLDERS = "/folders";
    private static final String MESSAGES = "/messages";
    private static final String VIEW = "/view";
    private static final String FOLDER_ID = "folderId";
    private static final String CONTENT = "/content";

    private static final String INBOX = "Inbox";

    private static final String CONTENT_TYPE = "Content-Type";
    private static final String APPLICATION_JSON = "application/json";

    private static final String FROM_ADDRESS = "fromAddress";
    private static final String TO_ADDRESS = "toAddress";
    private static final String SUBJECT = "subject";
    private static final String CONTENT_FIELD = "content";

    private static final String EXPUNGE = "expunge";

    final OAuth20Service service;
    final ZohoTokenManager tokenManager;

    static Zoho instance;

    private String cachedAccountId;
    private String cachedInboxFolderId;
    private String cachedMailboxAddress;

    private Zoho() {
        service = ZohoServiceFactory.buildService(CLIENT_ID, CLIENT_SECRET);
        tokenManager = new ZohoTokenManager(service, REFRESH_TOKEN);
    }

    synchronized public static Zoho getInstance() {
        if (instance == null)
            instance = new Zoho();
        return instance;
    }

    // devolve conta
    public ZohoAccount getAccount() throws Exception {
        var accessToken = new OAuth2AccessToken(tokenManager.getValidAccessToken());

        OAuthRequest request = new OAuthRequest(Verb.GET, MAIL_API_BASE + ACCOUNTS);
        service.signRequest(accessToken, request);

        try (Response response = service.execute(request)) {
            if (response.isSuccessful()) {
                var body = response.getBody();
                var data = JSON.decode(body, ZohoAccountReply.class).data();
                if (data == null || data.isEmpty())
                    return null;
                return data.get(0);
            } else {
                System.err.println(response.getCode() + SLASH + response.getBody());
                return null;
            }
        }
    }

    // devolve id da conta, guarda para evitar chamadas repetidas
    public String getAccountId() throws Exception {
        if (cachedAccountId != null)
            return cachedAccountId;
        var account = getAccount();
        if (account == null)
            return null;
        cachedAccountId = account.accountId();
        return cachedAccountId;
    }

    // devolve id do folder de Inbox, guarda para evitar chamadas repetidas
    public String getInboxFolderId() throws Exception {
        if (cachedInboxFolderId != null)
            return cachedInboxFolderId;

        var accountId = getAccountId();
        var accessToken = new OAuth2AccessToken(tokenManager.getValidAccessToken());

        OAuthRequest request = new OAuthRequest(Verb.GET, MAIL_API_BASE + ACCOUNTS + SLASH + accountId + FOLDERS);
        service.signRequest(accessToken, request);

        try (Response response = service.execute(request)) {
            if (response.isSuccessful()) {
                var body = response.getBody();
                var data = JSON.decode(body, ZohoFolderReply.class).data();
                if (data == null || data.isEmpty())
                    return null;
                for (ZohoFolder folder : data) {
                    if (INBOX.equalsIgnoreCase(folder.folderName())) {
                        cachedInboxFolderId = folder.folderId();
                        return cachedInboxFolderId;
                    }
                }
                return null;
            } else {
                System.err.println(response.getCode() + SLASH + response.getBody());
                return null;
            }
        }
    }

    // devolve endereco email da conta, guarda para evitar chamadas repetidas
    public String getMailboxAddress() throws Exception {
        if (cachedMailboxAddress != null)
            return cachedMailboxAddress;
        var account = getAccount();
        if (account == null)
            return null;
        cachedMailboxAddress = account.mailboxAddress();
        return cachedMailboxAddress;
    }

    // guarda o mail no zoho
    public boolean sendEmail(String subject, String body) throws Exception {
        var accountId = getAccountId();
        var toAddress = getMailboxAddress();
        var accessToken = new OAuth2AccessToken(tokenManager.getValidAccessToken());

        var payload = JSON.encode(Map.of(
                FROM_ADDRESS, toAddress,
                TO_ADDRESS, toAddress,
                SUBJECT, subject,
                CONTENT_FIELD, body));

        OAuthRequest request = new OAuthRequest(Verb.POST, MAIL_API_BASE + ACCOUNTS + SLASH + accountId + MESSAGES);
        request.addHeader(CONTENT_TYPE, APPLICATION_JSON);
        request.setPayload(payload);
        service.signRequest(accessToken, request);

        try (Response response = service.execute(request)) {
            if (!response.isSuccessful())
                System.err.println(response.getCode() + SLASH + response.getBody());
            return response.isSuccessful();
        }
    }

    // vai buscar todos os mails do zoho (na Inbox)
    public List<ZohoEmailInfo> listInboxEmails() throws Exception {
        var accountId = getAccountId();
        var inboxFolderId = getInboxFolderId();
        var accessToken = new OAuth2AccessToken(tokenManager.getValidAccessToken());

        OAuthRequest request = new OAuthRequest(Verb.GET,
                MAIL_API_BASE + ACCOUNTS + SLASH + accountId + MESSAGES + VIEW);
        request.addQuerystringParameter(FOLDER_ID, inboxFolderId);
        service.signRequest(accessToken, request);

        try (Response response = service.execute(request)) {
            if (response.isSuccessful()) {
                var body = response.getBody();
                var data = JSON.decode(body, ZohoEmailInfoReply.class).data();
                if (data == null || data.isEmpty())
                    return List.of();
                return data;
            } else {
                System.err.println(response.getCode() + SLASH + response.getBody());
                return List.of();
            }
        }
    }

    // vai buscar o conteudo de uma mensagem especifica
    public String getEmailContent(String messageId) throws Exception {
        var accountId = getAccountId();
        var inboxFolderId = getInboxFolderId();
        var accessToken = new OAuth2AccessToken(tokenManager.getValidAccessToken());

        OAuthRequest request = new OAuthRequest(Verb.GET,
                MAIL_API_BASE + ACCOUNTS + SLASH + accountId + FOLDERS + SLASH + inboxFolderId + MESSAGES + SLASH
                        + messageId + CONTENT);
        service.signRequest(accessToken, request);

        try (Response response = service.execute(request)) {
            if (response.isSuccessful()) {
                var body = response.getBody();
                var data = JSON.decode(body, ZohoContentReply.class).data();
                if (data == null)
                    return null;
                return data.content().replaceAll("<[^>]+>", "").trim();
            } else {
                System.err.println(response.getCode() + SLASH + response.getBody());
                return null;
            }
        }
    }

    // elimina uma mensagem especifica, permanentemente
    public boolean deleteEmail(String messageId) throws Exception {
        var accountId = getAccountId();
        var inboxFolderId = getInboxFolderId();
        var accessToken = new OAuth2AccessToken(tokenManager.getValidAccessToken());

        OAuthRequest request = new OAuthRequest(Verb.DELETE,
                MAIL_API_BASE + ACCOUNTS + SLASH + accountId + FOLDERS + SLASH + inboxFolderId + MESSAGES + SLASH
                        + messageId);
        request.addQuerystringParameter(EXPUNGE, "true");
        service.signRequest(accessToken, request);

        try (Response response = service.execute(request)) {
            if (!response.isSuccessful())
                System.err.println(response.getCode() + SLASH + response.getBody());
            return response.isSuccessful();
        }
    }

    // limpa a Inbox toda, para comecar com um clean state
    public void deleteAllEmails() throws Exception {
        var emails = listInboxEmails();
        for (var email : emails)
            deleteEmail(email.messageId());
    }

}