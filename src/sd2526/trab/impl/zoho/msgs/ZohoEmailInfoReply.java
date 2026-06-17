package sd2526.trab.impl.zoho.msgs;

import java.util.List;

public record ZohoEmailInfoReply(ZohoStatus status, List<ZohoEmailInfo> data) {}