package sd2526.trab.impl.replication;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import sd2526.trab.impl.rest.clients.RestReplicationClient;
import sd2526.trab.impl.utils.SyncPoint;
import sd2526.trab.impl.zookeeper.LeaderElection;

public class ReplicationManager {

    private static ReplicationManager instance;

    private LeaderElection leaderElection;
    private SyncPoint syncPoint;
    private AtomicLong counter;
    private ConcurrentHashMap<String, Long> maxSidPerDomain;
    private List<ReplicatedOperation> operationLog;
    // garante entrega FIFO, para cada secundario
    private final ConcurrentHashMap<String, ExecutorService> replicationExecutors = new ConcurrentHashMap<>();

    private ReplicationManager(String zkAddr, String myURI, String serviceName) {
        this.leaderElection = new LeaderElection(zkAddr, serviceName, myURI);
        this.syncPoint = SyncPoint.getSyncPoint();
        this.counter = new AtomicLong(0);
        this.maxSidPerDomain = new ConcurrentHashMap<>();
        this.operationLog = Collections.synchronizedList(new ArrayList<>());
        leaderElection.start();
    }

    // singleton
    public static synchronized void initialize(String zkAddr, String myURI, String serviceName) {
        if (instance == null)
            instance = new ReplicationManager(zkAddr, myURI, serviceName);
    }

    public static ReplicationManager getInstance() {
        return instance;
    }

    // leaderElection
    public boolean isPrimary() {
        return leaderElection.isPrimary();
    }

    public String getPrimaryURI() {
        return leaderElection.getPrimaryURI();
    }

    public List<String> getSecondaryURIs() {
        return leaderElection.getSecondaryURIs();
    }

    // numero de sequencia: usar sempre o ultimo do syncPoint mais um
    public synchronized long assignSid() {
        long version = syncPoint.getVersion();
        if (counter.get() < version)
            counter.set(version);
        return counter.incrementAndGet();
    }

    // primario chama apos executar: guarda operacao, replica para replicas e so
    // depois atualiza syncPoint
    public void recordAndReplicate(ReplicatedOperation op) {
        operationLog.add(op);
        replicateToPeers(op);
        syncPoint.setResult(op.getSid(), op.getResultId());
    }

    private void replicateToPeers(ReplicatedOperation op) {
        leaderElection.getSecondaryURIs().forEach(
            uri -> submitToSecondary(uri, () -> new RestReplicationClient(uri).replicateOperation(op))
        );
    }

    // envia todas as operações do log ao secundario novo ou que reiniciou
    public void catchUpSecondary(String uri) {
        new ArrayList<>(operationLog).forEach(
            op -> submitToSecondary(uri, () -> new RestReplicationClient(uri).replicateOperation(op))
        );
    }

    // enfileira job no executor do secundario
    private void submitToSecondary(String uri, Runnable job) {
        replicationExecutors.computeIfAbsent(uri,
            u -> Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r);
                t.setUncaughtExceptionHandler((thr, ex) -> ex.printStackTrace());
                return t;
            })
        ).submit(job);
    }

    // secundario usa para garantir coerencia
    public void applyOperation(ReplicatedOperation op) {
        operationLog.add(op);
        //atualizar maxSid (op remotas)
        if (op.getType() == ReplicatedOperation.Type.REMOTE_POST_MESSAGE) {
            checkAndUpdateMaxSid(op.getOriginDomain(), op.getOriginSid());
        }

        syncPoint.setResult(op.getSid(), op.getResultId());
    }

    // deduplicacao operacoes remotas
    public synchronized boolean checkAndUpdateMaxSid(String domain, long sid) {
        Long current = maxSidPerDomain.get(domain);
        if (current != null && sid <= current)
            // op ja foi executada
            return false;
        // caso contrario atualiza sid e devolve true -> pode executar
        maxSidPerDomain.put(domain, sid);
        return true;
    }
}