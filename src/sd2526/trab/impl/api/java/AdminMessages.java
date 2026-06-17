package sd2526.trab.impl.api.java;

import sd2526.trab.api.Message;
import sd2526.trab.api.java.Result;
import sd2526.trab.impl.replication.ReplicatedOperation;

public interface AdminMessages {

	Result<Void> remotePostMessage(Message m);

	Result<Void> remoteDeleteMessage(String mid);

	Result<Void> remoteDeleteUserInbox(String name);

	default Result<Void> replicateOperation(ReplicatedOperation op) {
		return Result.error(Result.ErrorCode.NOT_IMPLEMENTED);
	}

	default Result<Void> removeFromInboxDirect(String name, String mid) {
		return Result.error(Result.ErrorCode.NOT_IMPLEMENTED);
	}
}
