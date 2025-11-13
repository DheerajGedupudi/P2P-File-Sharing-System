import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.locks.*;
import java.util.regex.*;

public class Server {
    // private static Map<String, Map<InetAddress, Set<Integer>>> musicDirectory;
    private static MusicDirectory musicDirectory;

    public static void main(String[] args) throws IOException {
        musicDirectory = new MusicDirectory();

        ServerSocket serverSocket = new ServerSocket(PortFinderOfServer.findAvailablePort(), 0,
                InetAddress.getLocalHost());
        System.out.println("server starts at IP address " +
                InetAddress.getLocalHost().getHostAddress() +
                " and port number " + serverSocket.getLocalPort());

        while (true) {
            try {
                Socket clientSocket = serverSocket.accept();
                System.out.println("New client connected: " +
                        clientSocket.getInetAddress().getHostAddress() + ":" + clientSocket.getPort());
                // Start new thread for each client
                new Thread(new ClientHandler(clientSocket, musicDirectory)).start();
            } catch (IOException e) {
                System.out.println("Error accepting client: " + e.getMessage());
            }
        }
    }
}

class PortFinderOfServer {
    private static final int MIN_PORT = 1024;
    private static final int MAX_PORT = 65535;

    public static int findAvailablePort() {
        Random rand = new Random();
        while (true) {
            int port = rand.nextInt(MAX_PORT - MIN_PORT) + MIN_PORT;
            try {
                ServerSocket serverSocket = new ServerSocket(port);
                serverSocket.close();
                return port;
            } catch (IOException e) {
                // Port not available, try another one
                continue;
            }
        }
    }
}

class ClientHandler implements Runnable {
    private MusicDirectory musicDirectory;
    private final Socket clientSocket;
    private DataInputStream dis;
    private DataOutputStream dos;

    // Regexes
    private static final String MUSIC_NAME_REGEX = "(\\s*)\"[^\"]+\"(\\s*)";
    private static final String IP_ADDRESS_REGEX = "(\\s*)(\\d+\\.\\d+\\.\\d+\\.\\d+)(\\s*)";
    private static final String PORT_REGEX = "(\\s*)(\\d+)(\\s*)";
    private static final String GET_Request_REGEX = "^get\\(" + MUSIC_NAME_REGEX + "\\);$";
    private static final String PUT_Request_REGEX = "^put\\(" + MUSIC_NAME_REGEX + "[,]" + IP_ADDRESS_REGEX + "[,]"
            + PORT_REGEX + "\\);$";
    private static final String DELETE_Request_REGEX = "^delete\\(" + MUSIC_NAME_REGEX + "[,]" + IP_ADDRESS_REGEX
            + "[,]" + PORT_REGEX + "\\);$";

    // Patterns
    private static final Pattern GET_PATTERN = Pattern.compile(GET_Request_REGEX);
    private static final Pattern PUT_PATTERN = Pattern.compile(PUT_Request_REGEX);
    private static final Pattern DELETE_PATTERN = Pattern.compile(DELETE_Request_REGEX);

    public ClientHandler(Socket clientSocket, MusicDirectory musicDirectory) {
        this.clientSocket = clientSocket;
        this.musicDirectory = musicDirectory;
        this.dis = null;
        this.dos = null;
        try {
            this.dis = new DataInputStream(clientSocket.getInputStream());
            this.dos = new DataOutputStream(clientSocket.getOutputStream());
        } catch (Exception e) {
            System.out.println("error connecting to client");
            return;
        }
    }

    @Override
    public void run() {
        try {
            System.out.println("Waiting for requests");
            while (true) {
                String message = dis.readUTF();
                System.out.println("Recieved request : " + message);
                Matcher getMatcher = GET_PATTERN.matcher(message);
                Matcher putMatcher = PUT_PATTERN.matcher(message);
                Matcher deleteMatcher = DELETE_PATTERN.matcher(message);

                if (getMatcher.matches()) {
                    String musicName = message.substring(message.indexOf('"') + 1, message.lastIndexOf('"')).trim();
                    new Thread(new GetResponseHandler(dos, dis, musicName, musicDirectory)).start();
                } else if (putMatcher.matches()) {
                    int musicName_ending = message.lastIndexOf('"');
                    int ip_ending = message.lastIndexOf(',');
                    String musicName = message.substring(message.indexOf('"') + 1, message.lastIndexOf('"')).trim();
                    String ipAddressString = message.substring(message.indexOf(',', musicName_ending) + 1,
                            message.lastIndexOf(',')).trim();
                    String portString = message.substring(message.lastIndexOf(',', ip_ending) + 1,
                            message.lastIndexOf(')')).trim();
                    new Thread(new PutResonseHandler(dos, dis, musicName, ipAddressString, portString, musicDirectory))
                            .start();
                } else if (deleteMatcher.matches()) {
                    int musicName_ending = message.lastIndexOf('"');
                    int ip_ending = message.lastIndexOf(',');
                    String musicName = message.substring(message.indexOf('"') + 1, message.lastIndexOf('"')).trim();
                    String ipAddressString = message.substring(message.indexOf(',', musicName_ending) + 1,
                            message.lastIndexOf(',')).trim();
                    String portString = message.substring(message.lastIndexOf(',', ip_ending) + 1,
                            message.lastIndexOf(')')).trim();
                    new Thread(new DeleteResonseHandler(dos, dis, clientSocket, musicName, ipAddressString, portString,
                            musicDirectory)).start();
                } else {
                    if (message.equals("exit")) {
                        break;
                    }
                }
            }
        } catch (

        IOException e) {
            System.out.println("Client connection interrupted: " + clientSocket.getInetAddress().getHostAddress() + ":"
                    + clientSocket.getPort());
        } finally {
            System.out.println("Client disconnected: " + clientSocket.getInetAddress().getHostAddress() + ":"
                    + clientSocket.getPort());
            closeConnection();
        }
    }

    private void closeConnection() {
        try {
            if (dis != null)
                dis.close();
            if (dos != null)
                dos.close();
            if (clientSocket != null)
                clientSocket.close();
        } catch (IOException e) {
            System.out.println("Error closing connection: " + e.getMessage());
        }
    }
}

class GetResponseHandler implements Runnable {
    private final DataInputStream dis;
    private final DataOutputStream dos;
    private final String musicName;
    private final MusicDirectory musicDirectory;

    GetResponseHandler(DataOutputStream dos, DataInputStream dis, String musicName, MusicDirectory musicDirectory) {
        this.dis = dis;
        this.dos = dos;
        this.musicName = musicName;
        this.musicDirectory = musicDirectory;
    }

    @Override
    public void run() {
        try {
            dos.writeBoolean(true);
            if (musicDirectory.contains(musicName)) {
                dos.writeBoolean(true);
                dos.writeUTF(musicDirectory.getRandomSource(musicName));
            } else {
                dos.writeBoolean(false);
            }
        } catch (Exception e) {
            System.out.println("Error processing get request");
        }
    }
}

class PutResonseHandler implements Runnable {
    private final DataInputStream dis;
    private final DataOutputStream dos;
    private final String musicName;
    private InetAddress ipAddress;
    private int port;
    private MusicDirectory musicDirectory;

    PutResonseHandler(DataOutputStream dos, DataInputStream dis, String musicName, String ipAddressString,
            String portString, MusicDirectory musicDirectory) {
        this.dis = dis;
        this.dos = dos;
        this.musicDirectory = musicDirectory;
        this.musicName = musicName;
        this.ipAddress = null;
        this.port = -1;
        try {
            this.ipAddress = InetAddress.getByName(ipAddressString);
        } catch (UnknownHostException ue) {
            System.out.println("Error identifying put request's ip address : " + ipAddressString);
            return;
        }
        this.port = Integer.parseInt(portString);
    }

    @Override
    public void run() {
        try {
            System.out.println("hash table before adding : " + this.musicDirectory);
            dos.writeBoolean(true);
            if (musicDirectory.containsMusicAndClientInfo(musicName, ipAddress, port)) {
                dos.writeBoolean(true);
            } else {
                dos.writeBoolean(false);
                System.out.println("Adding");
                if (musicDirectory.add(musicName, ipAddress, port)) {
                    dos.writeBoolean(true);
                } else {
                    dos.writeBoolean(false);
                }
                System.out.println("hash table after adding : " + this.musicDirectory);
            }
        } catch (Exception e) {
            System.out.println("Error handling put response");
        }
    }
}

class DeleteResonseHandler implements Runnable {
    private final DataInputStream dis;
    private final DataOutputStream dos;
    private final Socket socket;
    private final String musicName;
    private InetAddress ipAddress;
    private int port;
    private MusicDirectory musicDirectory;

    @Override
    public void run() {
        try {
            System.out.println("hash table before deleting : " + this.musicDirectory);
            dos.writeBoolean(true);
            if (musicDirectory.containsMusicAndClientInfo(musicName, ipAddress, port)) {
                dos.writeBoolean(true);
                System.out.println("Deleting");
                if (musicDirectory.delete(musicName, ipAddress, port)) {
                    dos.writeBoolean(true);
                } else {
                    dos.writeBoolean(false);
                }
                System.out.println("hash table after deleting : " + this.musicDirectory);
            } else {
                dos.writeBoolean(false);
            }
        } catch (Exception e) {
            System.out.println("Error handling put response");
        }
    }

    DeleteResonseHandler(DataOutputStream dos, DataInputStream dis, Socket socket, String musicName,
            String ipAddressString,
            String portString, MusicDirectory musicDirectory) {
        this.dis = dis;
        this.dos = dos;
        this.socket = socket;
        this.musicDirectory = musicDirectory;
        this.musicName = musicName;
        this.ipAddress = null;
        this.port = -1;
        try {
            this.ipAddress = InetAddress.getByName(ipAddressString);
        } catch (UnknownHostException ue) {
            System.out.println("Error identifying put request's ip address : " + ipAddressString);
            return;
        }
        this.port = Integer.parseInt(portString);
    }
}

class MD5_SUM {
    public static int md5sum(String key, int capacity) {
        int md5sum = 0;
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");

            byte[] hashBytes = md.digest(key.getBytes(StandardCharsets.UTF_8));

            for (byte b : hashBytes) {
                md5sum += Byte.toUnsignedInt(b);
            }
        } catch (NoSuchAlgorithmException e) {
            System.out.println("Error fetching MD5 Hashing Algorithm");
            System.exit(1);
        }
        return (md5sum + capacity) % capacity;
    }
}

class MusicDirectory {

    private static Bucket[] hashTable;
    private static int size; // filled size
    private static int capacity;
    private static int k_for_resize;

    MusicDirectory() {
        this.k_for_resize = 1;
        this.capacity = getSizeForK(k_for_resize);
        this.hashTable = new Bucket[capacity];
        this.size = 0;
    }

    private int getSizeForK(int k) {
        int powered = (int) Math.pow(2, (2 * k) + 1);
        return powered - 1;
    }

    private void resize() {
        k_for_resize++;
        int newCapacity = getSizeForK(k_for_resize);
        Bucket[] newHashTable = new Bucket[newCapacity];
        for (Bucket bucket : this.hashTable) {
            Node curr = bucket.head;
            while (curr != null) {
                String value = curr.musicName;
                int index = MD5_SUM.md5sum(value, newCapacity);
                if (newHashTable[index] == null) {
                    newHashTable[index] = new Bucket();
                }
                newHashTable[index].add(value);
            }
        }
        this.capacity = newCapacity;
        this.hashTable = newHashTable;
    }

    boolean contains(String musicName) {
        int index = MD5_SUM.md5sum(musicName, this.capacity);
        Bucket bucket = this.hashTable[index];
        if (bucket == null) {
            return false;
        }
        return bucket.contains(musicName);
    }

    boolean containsMusicAndClientInfo(String musicName, InetAddress ipAddress, int port) {
        int index = MD5_SUM.md5sum(musicName, this.capacity);
        Bucket bucket = this.hashTable[index];
        if (bucket == null) {
            return false;
        }
        if (bucket.contains(musicName)) {
            Node musicNode = bucket.getNodeFromBucket(musicName);
            String value = ipAddress.getHostAddress() + ":" + Integer.toString(port);
            return musicNode.availableClientSet.contains(value);
        }
        return false;
    }

    boolean add(String musicName, InetAddress ipAddress, int port) {
        String value = ipAddress.getHostAddress() + ":" + Integer.toString(port);

        int index = MD5_SUM.md5sum(musicName, this.capacity);

        // Check if music already exists
        if (containsMusicAndClientInfo(musicName, ipAddress, port)) {
            return false;
        }

        // Create bucket if it doesn't exist
        if (this.hashTable[index] == null) {
            this.hashTable[index] = new Bucket();
        }

        // Per-bucket lock while creating/fetching node and mutating the set
        Bucket bucket = this.hashTable[index];
        ReentrantLock bl = bucket.getLock();
        bl.lock();
        try {
            // Create Node if it doesn't exist
            Node node = this.hashTable[index].getNodeFromBucket(musicName);
            if (node == null) {
                this.hashTable[index].add(musicName);
                node = this.hashTable[index].getNodeFromBucket(musicName);
            }

            // Create node and add the music and client info
            node.availableClientSet.add(value);
        } finally {
            bl.unlock();
        }
        return true;
    }

    boolean delete(String musicName, InetAddress ipAddress, int port) {
        String value = ipAddress.getHostAddress() + ":" + Integer.toString(port);

        int index = MD5_SUM.md5sum(musicName, this.capacity);

        // Check if music doesn't exists
        if (containsMusicAndClientInfo(musicName, ipAddress, port) == false) {
            return false;
        }

        // Per-bucket lock while removing source and possibly deleting node
        Bucket bucket = this.hashTable[index];
        ReentrantLock bl = bucket.getLock();
        bl.lock();
        try {
            // Get music node
            Node node = this.hashTable[index].getNodeFromBucket(musicName);

            // remove source
            node.availableClientSet.remove(value);
            if (node.availableClientSet.size() == 0) {
                this.hashTable[index].deleteNode(node);
            }
        } finally {
            bl.unlock();
        }
        return true;
    }

    String getRandomSource(String musicName) {
        if (contains(musicName)) {
            int hash_index = MD5_SUM.md5sum(musicName, capacity);
            Bucket bucket = this.hashTable[hash_index];
            ReentrantLock bl = bucket.getLock();
            bl.lock();
            try {
                Set<String> availableClients = this.hashTable[hash_index].getNodeFromBucket(musicName).availableClientSet;
                if (availableClients.size() == 0) {
                    return null;
                }
                Random rand = new Random();
                int randomIndex = rand.nextInt(availableClients.size());
                int index = 0;
                for (String source : availableClients) {
                    if (randomIndex == index) {
                        return source;
                    }
                    index++;
                }
            } finally {
                bl.unlock();
            }
        }
        return null;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (Bucket b : this.hashTable) {
            if (b != null) {
                sb.append("\t" + b);
            }
        }
        return sb.toString();
    }

}

class Bucket {
    Node head;
    Node tail;
    private final ReentrantLock lock;
    int bucketSize;

    Bucket() {
        this.head = null;
        this.tail = null;
        this.lock = new ReentrantLock();
        this.bucketSize = 0;
    }

    ReentrantLock getLock() {
        return this.lock;
    }

    boolean contains(String string) {
        Node curr = head;
        while (curr != null) {
            if (curr.musicName.equals(string)) {
                return true;
            }
            curr = curr.next;
        }
        return false;
    }

    Node getNodeFromBucket(String string) {
        Node curr = head;
        while (curr != null) {
            if (curr.musicName.equals(string)) {
                return curr;
            }
            curr = curr.next;
        }
        return null;
    }

    void add(String musicName) {
        bucketSize++;
        Node node = new Node(musicName);

        // is First node
        if (this.head == null) {
            this.head = node;
            this.tail = node;
            return;
        }

        // else add to end
        this.tail.next = node;
        node.prev = this.tail; // Fixed: was this.tail.prev
        this.tail = node;
    }

    void delete(String string) {
        Node curr = head;
        while (curr != null) {
            if (curr.musicName.equals(string)) {
                deleteNode(curr);
                bucketSize--;
                return;
            }
            curr = curr.next;
        }
    }

    void deleteNode(Node node) {
        // this node is the only node in this bucket
        if (this.head == this.tail && this.head == node) {
            this.head = null;
            this.tail = null;
        } else {
            // is First node
            if (this.head == node) {
                this.head.next.prev = null;
                this.head = this.head.next;
                return;
            }
            // is Last Node
            if (this.tail == node) {
                this.tail.prev.next = null;
                this.tail = this.tail.prev;
                return;
            }
            // neither first node nor last node
            node.prev.next = node.next;
            node.next.prev = node.prev;
        }
    }

    @Override
    public String toString() {
        Node curr = this.head;
        StringBuilder sb = new StringBuilder();
        while (curr != null) {
            sb.append(curr);
            curr = curr.next;
        }
        return sb.toString();
    }
}

class Node {

    String musicName;
    Set<String> availableClientSet;

    Node next;
    Node prev;

    Node(String musicName) {
        this.musicName = musicName;
        this.availableClientSet = new HashSet<>();
        this.next = null;
        this.prev = null;
    }

    @Override
    public String toString() {
        return "Node [musicName=" + musicName + ", availableClientSet=" + availableClientSet + "]";
    }

}
