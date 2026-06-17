package sd2526.trab.impl.zookeeper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Logger;

import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.KeeperException;
import org.apache.zookeeper.WatchedEvent;
import org.apache.zookeeper.Watcher;
import org.apache.zookeeper.ZooDefs;
import org.apache.zookeeper.ZooKeeper;

import sd2526.trab.impl.replication.ReplicationManager;

public class LeaderElection implements Watcher {
	private static Logger Log = Logger.getLogger(LeaderElection.class.getName());

	static {
		// summarizes the logging format
		System.setProperty("java.util.logging.SimpleFormatter.format", "%4$s: %5$s\n");
		System.setProperty("java.util.logging.level", "ERROR");
	}

	private String zookeeperAddress;
	private String myZNode;
	private String leader;
	private String zDir;
	private ZooKeeper zk;
	private String myURI;
	private String leaderURI;
	private List<String> allReplicaURIs;

	/**
	 * @param zooAddress  a string in the format host:port that allows to contact
	 *                    the zookeeper service
	 * @param serviceName the name of the service for which we are conducting leader
	 *                    election
	 */
	public LeaderElection(String zooAddress, String serviceName, String myURI) {
		this.zookeeperAddress = zooAddress;
		this.zDir = "/" + serviceName;
		this.myURI=myURI;
		this.leaderURI="";
		this.leader = "leader";
		this.myZNode = "";
		this.allReplicaURIs = new ArrayList<>();
	}

	public void start() {
		try {
			zk = new ZooKeeper(zookeeperAddress, 3000, this);

			try {
				// Try to create the main znode for the service (might already exist)
				zk.create(zDir, null, ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
			} catch (KeeperException | InterruptedException e) {
				Log.info("Cloud not create the zkNode: " + zDir + "(" + e.getMessage() + ")");
			}

			// Create the ephemeral znode for the host itself
			myZNode = zk.create(zDir + "/host_", myURI.getBytes(), ZooDefs.Ids.OPEN_ACL_UNSAFE,
					CreateMode.EPHEMERAL_SEQUENTIAL);

			Log.info("Created my personal znode: " + myZNode);

			myZNode = myZNode.substring(myZNode.lastIndexOf("/") + 1);

			//The watch will trigger immediatly because there is at least one node below the root zknode
			zk.getChildren(zDir, true);

		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	@Override
	public void process(WatchedEvent event) {
		try {
			List<String> children = zk.getChildren(zDir, true);
			this.checkLeadership(children);
		} catch (KeeperException | InterruptedException e) {
			e.printStackTrace();
		}
	}

	//ordena, define o primeiro como lider e guarda as replicas
	private synchronized void checkLeadership(List<String> znodes) {
		try {
			Collections.sort(znodes);
			this.leader = znodes.get(0);

			Log.info("Leader znode: " + this.leader);

			byte[] data = zk.getData(zDir + "/" + this.leader, false, null);
			this.leaderURI = new String(data);

			List<String> uris = new ArrayList<>();
            for (String znode : znodes) {
                byte[] d = zk.getData(zDir + "/" + znode, false, null);
                if (d != null) uris.add(new String(d));
            }

			// primario deteta secundarios novos/reiniciados antes de atualizar a lista
			if (isPrimary()) {
				ReplicationManager rm = ReplicationManager.getInstance();
				if (rm != null) {
					for (String uri : uris) {
						if (!uri.equals(myURI) && !allReplicaURIs.contains(uri))
							rm.catchUpSecondary(uri);
					}
				}
			}

            this.allReplicaURIs = uris;

			Log.info("Leader = '" + leader + "' URI = " + leaderURI + " ; my znode = " + myZNode
					+ " ; isPrimary = " + isPrimary());
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	//verifica se é lider
	public synchronized boolean isPrimary() {
        return myURI.equals(leaderURI);
    }

	//devolve o uri do lider
	public synchronized String getPrimaryURI() {
        return leaderURI;
    }

	public synchronized List<String> getSecondaryURIs() {
        List<String> secondaries = new ArrayList<>(allReplicaURIs);
        secondaries.remove(myURI);
        return secondaries;
    }
}