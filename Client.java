import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

public class Client {
    private static String name;
    private static InetAddress serverAddress;
    private static int serverPort;
    private static FileServer fileServer;

    public static String getName() {
        return name;
    }

    public static void setName(String nameParam) {
        name = nameParam;
    }

    public static InetAddress getServerAddress() {
        return serverAddress;
    }

    public static void setServerAddress(String serverAddressString) {
        try {
            serverAddress = InetAddress.getByName(serverAddressString);
        } catch (UnknownHostException e) {
            System.out.println("Server Address not valid");
            e.printStackTrace();
            System.exit(0);
        }
    }

    public static int getServerPort() {
        return serverPort;
    }

    public static void setServerPort(int serverPortParam) {
        serverPort = serverPortParam;
    }

    public static boolean isValidIPv4(String ip) {
        if (ip == null || ip.isEmpty()) {
            return false;
        }
        String[] octets = ip.split("\\.");
        if (octets.length != 4) {
            return false;
        }
        for (String octet : octets) {
            try {
                int value = Integer.parseInt(octet);
                if (value < 0 || value > 255) {
                    return false;
                }
                if (value != 0 && octet.startsWith("0")) {
                    return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidPort(int port) {
        return port > 1023 && port < 65546;
    }

    public static void main(String[] args) throws IOException, ConnectException {

        if (args.length != 3) {
            System.out.println("Please provide 3 arguments");
            return;
        }
        if (!isValidIPv4(args[1])) {
            System.out.println("Please provide valid ipv4");
            return;
        }
        setName(args[0]);
        setServerAddress(args[1]);
        if (args[2].matches("[0-9]+")) {
            if (args[2].length() > 7) {
                System.out.println("Please provide valid port number. Within the range of [1024, 65545]");
                return;
            }
            int num = Integer.parseInt(args[2]);
            if (!isValidPort(num)) {
                System.out.println("Please provide valid port number. Within the range of [1024, 65545]");
                return;
            }
            setServerPort(num);
        } else {
            System.out.println("Please provide valid port number. Please give an integer");
            return;
        }

        Socket socket = null;
        try {
            socket = new Socket(getServerAddress().getHostAddress(), getServerPort(),
                    InetAddress.getLocalHost(), PortFinderOfClient.findAvailablePort());
        } catch (Exception e) {
            System.out.println("No Server found in given address and port");
            return;
        }

        Scanner sc = new Scanner(System.in);
        DataInputStream dis = new DataInputStream(socket.getInputStream());
        DataOutputStream dos = new DataOutputStream(socket.getOutputStream());
        System.out.println("Connected to server");

        // Initialize and start the file server
        fileServer = new FileServer(getName(), socket.getInetAddress(), PortFinderOfClient.findAvailablePort());
        new Thread(fileServer).start();
        System.out.println("The file server of this client has started in : " + fileServer.getIpAddress() + ":"
                + fileServer.getPort());

        String firstMessage = sc.nextLine();
        if (firstMessage.equals("random")) {

            AutoTestClient autoTestClient = new AutoTestClient(
                    getName(), // client name
                    getServerAddress().getHostAddress(), // server IP
                    getServerPort(), // server port
                    sc, // existing scanner
                    dis, // existing DataInputStream
                    dos, // existing DataOutputStream
                    socket, // existing socket
                    fileServer // existing FileServer
            );

            autoTestClient.runAutoTest();

            System.exit(0);

        } else if (firstMessage.equals("manual")) {

        } else {
            System.out.println("Please specify random or manual");
            System.exit(0);
        }

        while (true) {
            System.out.print(getName() + ">");
            String inputString = sc.nextLine();
            if (inputString.equals("exit")) {
                break;
            }
            new RequestMaker(inputString, socket, dis, dos, fileServer).run();
        }

        // Cleanup
        dos.writeUTF("exit");
        dis.close();
        dos.close();
        socket.close();
        fileServer.shutdown(); // Added cleanup for file server
        System.out.println("Exited Successfully");
        System.exit(0);
    }
}

class PortFinderOfClient {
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

class FileServer implements Runnable {
    private final String serverName;
    private ServerSocket serverSocket;
    private Map<String, File> availableFiles;
    private final String baseDir;
    private final String clientDir;
    private final File baseDirFile;
    private final File clientDirFile;

    FileServer(String serverName, InetAddress ipAddress, int port) {
        this.serverName = serverName;
        this.availableFiles = new HashMap<>();
        this.serverSocket = null;

        // Initialize directory paths
        this.baseDir = "/tmp/xdgcache-" + System.getProperty("user.name");
        this.clientDir = this.baseDir + "/" + serverName;
        this.baseDirFile = new File(this.baseDir);
        this.clientDirFile = new File(this.clientDir);

        // Initialize server socket
        try {
            this.serverSocket = new ServerSocket(port, 5, InetAddress.getLocalHost());
            initializeDirectories();
        } catch (IOException io) {
            System.out.println("Error initializing file server");
            io.printStackTrace();
            System.exit(1);
        }
    }

    private void initializeDirectories() throws IOException {
        // Create base directory if it doesn't exist
        if (!baseDirFile.exists()) {
            if (!baseDirFile.mkdir()) {
                throw new IOException("Failed to create base directory");
            }
            setPermissions777(baseDirFile);
        }

        // Create client directory if it doesn't exist
        if (!clientDirFile.exists()) {
            if (!clientDirFile.mkdir()) {
                throw new IOException("Failed to create client directory");
            }
            setPermissions777(clientDirFile);
        }
    }

    private void setPermissions777(File file) {
        file.setReadable(true, false); // readable by all
        file.setWritable(true, false); // writable by all
        file.setExecutable(true, false); // executable by all
    }

    private void setPermissions666(File file) {
        file.setReadable(true, false); // readable by all
        file.setWritable(true, false); // writable by all
        file.setExecutable(false, false); // not executable
    }

    public boolean addFile(String musicName, String content) {
        try {
            // Create file path
            File newFile = new File(clientDir + "/" + musicName + ".txt");

            // If file already exists, don't overwrite it
            if (newFile.exists()) {
                // Just add to available files if not already there
                if (!availableFiles.containsKey(musicName)) {
                    availableFiles.put(musicName, newFile);
                }
                return true;
            }

            // Create new file with music name as the content
            try (FileWriter writer = new FileWriter(newFile)) {
                writer.write(musicName); // Just write the music name, ignore the content parameter
            }

            // Set file permissions to 666
            setPermissions666(newFile);

            // Add to available files
            availableFiles.put(musicName, newFile);

            return true;
        } catch (IOException e) {
            System.err.println("Error adding file: " + e.getMessage());
            return false;
        }
    }

    public File getFile(String musicName) {
        File file = availableFiles.get(musicName);
        if (file != null && file.exists() && file.canRead()) {
            return file;
        }
        return null;
    }

    public boolean deleteFile(String musicName) {
        File file = availableFiles.get(musicName);
        if (file != null && file.exists()) {
            boolean deleted = file.delete();
            if (deleted) {
                availableFiles.remove(musicName);
                return true;
            }
        }
        return false;
    }

    public String readFileContent(String musicName) {
        File file = getFile(musicName);
        if (file == null) {
            return null;
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            StringBuilder content = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }
            return content.toString();
        } catch (IOException e) {
            System.err.println("Error reading file: " + e.getMessage());
            return null;
        }
    }

    public String getIpAddress() {
        return this.serverSocket.getInetAddress().getHostAddress();
    }

    public int getPort() {
        return this.serverSocket.getLocalPort();
    }

    @Override
    public void run() {
        System.out.println("File server of " + this.serverName + " started. Waiting for File Requests");
        System.out.println("File server directory: " + this.clientDir);

        while (true) {
            try {
                Socket fileRequesterSocket = serverSocket.accept();
                System.out.println("New File Request from client: " +
                        fileRequesterSocket.getInetAddress().getHostAddress() + ":" + fileRequesterSocket.getPort());
                new Thread(new FileRequestHandler(fileRequesterSocket, this)).start();
            } catch (IOException e) {
                System.out.println("Error accepting file request: " + e.getMessage());
            }
        }
    }

    // Method to check if a file exists
    public boolean hasFile(String musicName) {
        return availableFiles.containsKey(musicName) && availableFiles.get(musicName).exists();
    }

    // Method to list all available files
    public Set<String> listAvailableFiles() {
        return availableFiles.keySet();
    }

    // Method to get total number of files
    public int getFileCount() {
        return availableFiles.size();
    }

    // Method to clean up resources
    public void shutdown() {
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException e) {
            System.err.println("Error shutting down file server: " + e.getMessage());
        }
    }
}

class FileRequestHandler implements Runnable {
    private final Socket fileRequesterSocket;
    private FileServer fileServer;
    private DataInputStream dis;
    private DataOutputStream dos;

    FileRequestHandler(Socket fileRequesterSocket, FileServer fileServer) {
        this.fileRequesterSocket = fileRequesterSocket;
        this.fileServer = fileServer;
        this.dis = null;
        this.dos = null;
        try {
            this.dis = new DataInputStream(fileRequesterSocket.getInputStream());
            this.dos = new DataOutputStream(fileRequesterSocket.getOutputStream());
        } catch (Exception e) {
            System.out.println("Error responding to file request");
            return;
        }
    }

    @Override
    public void run() {
        try {
            String musicName = dis.readUTF();
            String content = fileServer.readFileContent(musicName);
            if (content != null) {
                dos.writeUTF(content);
            } else {
                dos.writeUTF("File not found or not accessible");
            }
        } catch (IOException io) {
            System.out.println("Error while communicating with the File Requester");
        } finally {
            try {
                dis.close();
                dos.close();
                fileRequesterSocket.close();
            } catch (IOException e) {
                System.out.println("Error closing connections");
            }
        }
    }
}

class RequestMaker implements Runnable {
    private final Socket socket;
    private final String message;
    private final DataInputStream dis;
    private final DataOutputStream dos;
    private final FileServer fileServer;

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

    RequestMaker(String requestString, Socket socket, DataInputStream dis, DataOutputStream dos,
            FileServer fileServer) {
        this.socket = socket;
        this.message = requestString;
        this.dis = dis;
        this.dos = dos;
        this.fileServer = fileServer;
    }

    public static boolean isValidIPv4(String ip) {
        if (ip == null || ip.isEmpty())
            return false;
        String[] octets = ip.split("\\.");
        if (octets.length != 4)
            return false;
        for (String octet : octets) {
            try {
                int value = Integer.parseInt(octet);
                if (value < 0 || value > 255)
                    return false;
                if (value != 0 && octet.startsWith("0"))
                    return false;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    private boolean isValidPort(int port) {
        return port > 1023 && port < 65546;
    }

    @Override
    public void run() {
        System.out.println("Processing Request : " + message);
        Matcher getMatcher = GET_PATTERN.matcher(message);
        Matcher putMatcher = PUT_PATTERN.matcher(message);
        Matcher deleteMatcher = DELETE_PATTERN.matcher(message);

        try {
            if (getMatcher.matches() || putMatcher.matches() || deleteMatcher.matches()) {
                dos.writeUTF(this.message);
            }

            if (getMatcher.matches()) {
                String musicName = message.substring(message.indexOf('"') + 1, message.lastIndexOf('"')).trim();
                new GetRequestHandler(dos, dis, musicName, Client.getName(), fileServer).run();
            } else if (putMatcher.matches()) {
                int musicName_ending = message.lastIndexOf('"');
                int ip_ending = message.lastIndexOf(',');
                String musicName = message.substring(message.indexOf('"') + 1, message.lastIndexOf('"')).trim();
                String ipAddressString = message.substring(message.indexOf(',', musicName_ending) + 1,
                        message.lastIndexOf(',')).trim();
                String portString = message.substring(message.lastIndexOf(',', ip_ending) + 1,
                        message.lastIndexOf(')')).trim();

                if (!isValidIPv4(ipAddressString)) {
                    System.out.println("Please provide valid IP Address");
                    return;
                }
                int port = Integer.parseInt(portString);
                if (!isValidPort(port)) {
                    System.out.println("Please provide valid Port Number");
                    return;
                }

                new PutRequestHandler(dos, dis, musicName, ipAddressString, portString, fileServer).run();
            } else if (deleteMatcher.matches()) {
                int musicName_ending = message.lastIndexOf('"');
                int ip_ending = message.lastIndexOf(',');
                String musicName = message.substring(message.indexOf('"') + 1, message.lastIndexOf('"')).trim();
                String ipAddressString = message.substring(message.indexOf(',', musicName_ending) + 1,
                        message.lastIndexOf(',')).trim();
                String portString = message.substring(message.lastIndexOf(',', ip_ending) + 1,
                        message.lastIndexOf(')')).trim();

                if (!isValidIPv4(ipAddressString)) {
                    System.out.println("Please provide valid IP Address");
                    return;
                }
                int port = Integer.parseInt(portString);
                if (!isValidPort(port)) {
                    System.out.println("Please provide valid Port Number");
                    return;
                }

                new DeleteRequestHandler(dos, dis, musicName, ipAddressString, portString, fileServer).run();
            } else {
                System.out.println("Please give valid input.");
                return;
            }
        } catch (Exception e) {
            System.out.println("Error making request");
            e.printStackTrace();
        }
    }
}

class GetRequestHandler implements Runnable {
    private final DataInputStream dis;
    private final DataOutputStream dos;
    private final String musicName;
    private final String clientName;
    private final FileServer fileServer;

    GetRequestHandler(DataOutputStream dos, DataInputStream dis, String musicName, String clientName,
            FileServer fileServer) {
        this.dis = dis;
        this.dos = dos;
        this.musicName = musicName;
        this.clientName = clientName;
        this.fileServer = fileServer;
    }

    @Override
    public void run() {
        try {
            boolean getRequestReceived = dis.readBoolean();
            System.out.println("The server received the get request");

            if (getRequestReceived) {
                boolean musicFound = dis.readBoolean();
                if (musicFound) {
                    System.out.println("Music found");
                    String client_String = dis.readUTF();
                    String content = getFromClient(client_String, musicName);

                    if (content != null) {
                        // Save the received content using FileServer
                        boolean saved = fileServer.addFile(musicName, content);
                        if (saved) {
                            System.out.println("File saved successfully: " + musicName);
                        } else {
                            System.out.println("Error saving file: " + musicName);
                        }
                        System.out.println("The content of the file is : ");
                        System.out.println(content);
                    }
                } else {
                    System.out.println("Music Not found");
                }
            } else {
                System.out.println("Error sending request");
            }
        } catch (Exception e) {
            System.out.println("Error in GetRequestHandler: " + e.getMessage());
        }
    }

    String getFromClient(String clientString, String musicName) {
        Socket fileRequestingSocket = null;
        DataInputStream tempDis = null;
        DataOutputStream tempDos = null;

        try {
            String ipAddressString = clientString.substring(0, clientString.indexOf(':'));
            String portString = clientString.substring(clientString.indexOf(':') + 1);
            int port = Integer.parseInt(portString);

            fileRequestingSocket = new Socket(ipAddressString, port);
            tempDis = new DataInputStream(fileRequestingSocket.getInputStream());
            tempDos = new DataOutputStream(fileRequestingSocket.getOutputStream());

            tempDos.writeUTF(musicName);
            String result = tempDis.readUTF();
            return result;

        } catch (Exception e) {
            System.out.println("Error fetching music. The File is not available anymore");
            return null;
        } finally {
            try {
                if (tempDis != null)
                    tempDis.close();
                if (tempDos != null)
                    tempDos.close();
                if (fileRequestingSocket != null)
                    fileRequestingSocket.close();
            } catch (IOException e) {
                System.out.println("Error closing connections");
            }
        }
    }
}

class PutRequestHandler implements Runnable {
    private final DataInputStream dis;
    private final DataOutputStream dos;
    private final String musicName;
    private InetAddress ipAddress;
    private int port;
    private final FileServer fileServer;

    PutRequestHandler(DataOutputStream dos, DataInputStream dis, String musicName,
            String ipAddressString, String portString, FileServer fileServer) {
        this.dis = dis;
        this.dos = dos;
        this.musicName = musicName;
        this.ipAddress = null;
        this.port = -1;
        this.fileServer = fileServer;

        try {
            this.ipAddress = InetAddress.getByName(ipAddressString);
            this.port = Integer.parseInt(portString);
        } catch (UnknownHostException ue) {
            System.out.println("Error resolving host address: " + ue.getMessage());
            return;
        } catch (NumberFormatException ne) {
            System.out.println("Invalid port number: " + ne.getMessage());
            return;
        }
    }

    @Override
    public void run() {
        try {
            boolean putRequestReceived = dis.readBoolean();
            System.out.println("Server received request: " + putRequestReceived);

            if (putRequestReceived) {
                boolean alreadyPresentAsSource = dis.readBoolean();
                if (alreadyPresentAsSource) {
                    System.out.println("Already present as a client");
                } else {
                    System.out.println("Not already present as a client, adding now");
                    boolean putOperationSuccess = dis.readBoolean();

                    if (putOperationSuccess) {
                        // Add file to local storage with proper permissions
                        boolean fileAdded = fileServer.addFile(musicName, musicName);

                        if (fileAdded) {
                            System.out.println("Added to the source list and file saved successfully. " +
                                    "Ready to serve other clients");
                        } else {
                            System.out.println("Error saving file locally");
                        }
                    } else {
                        System.out.println("Error adding to the source list");
                    }
                }
            } else {
                System.out.println("Error sending put request");
            }
        } catch (Exception e) {
            System.out.println("Error in PutRequestHandler: " + e.getMessage());
            e.printStackTrace();
        }
    }
}

class DeleteRequestHandler implements Runnable {
    private final DataInputStream dis;
    private final DataOutputStream dos;
    private final String musicName;
    private InetAddress ipAddress;
    private int port;
    private final FileServer fileServer; // Added FileServer reference

    DeleteRequestHandler(DataOutputStream dos, DataInputStream dis, String musicName,
            String ipAddressString, String portString, FileServer fileServer) { // Modified constructor
        this.dis = dis;
        this.dos = dos;
        this.musicName = musicName;
        this.ipAddress = null;
        this.port = -1;
        this.fileServer = fileServer;

        try {
            this.ipAddress = InetAddress.getByName(ipAddressString);
            this.port = Integer.parseInt(portString);
        } catch (UnknownHostException ue) {
            System.out.println("Error resolving host address: " + ue.getMessage());
            return;
        } catch (NumberFormatException ne) {
            System.out.println("Invalid port number: " + ne.getMessage());
            return;
        }
    }

    @Override
    public void run() {
        try {
            boolean deleteRequestReceived = dis.readBoolean();
            System.out.println("Server received request: " + deleteRequestReceived);

            if (deleteRequestReceived) {
                boolean alreadyPresentAsSource = dis.readBoolean();
                if (alreadyPresentAsSource) {
                    System.out.println("Present as a client. Deleting...");
                    boolean deleteOperationSuccess = dis.readBoolean();

                    if (deleteOperationSuccess) {
                        // Delete file from local storage
                        boolean fileDeleted = fileServer.deleteFile(musicName);

                        if (fileDeleted) {
                            System.out.println("Deleted from the source list and removed file successfully");
                        } else {
                            System.out.println("Error deleting local file");
                        }
                    } else {
                        System.out.println("Error deleting from the source list");
                    }
                } else {
                    System.out.println("Not present as a client");
                }
            } else {
                System.out.println("Error sending delete request");
            }
        } catch (Exception e) {
            System.out.println("Error in DeleteRequestHandler: " + e.getMessage());
            e.printStackTrace();
        }
    }
}

class AutoTestClient {
    private final String clientName;
    private final String serverIP;
    private final int serverPort;
    private final Scanner sc;
    private final DataInputStream dis;
    private final DataOutputStream dos;
    private final Socket socket;
    private final FileServer fileServer;
    private final Random random;

    public AutoTestClient(String clientName, String serverIP, int serverPort,
            Scanner sc, DataInputStream dis, DataOutputStream dos,
            Socket socket, FileServer fileServer) {
        this.clientName = clientName;
        this.serverIP = serverIP;
        this.serverPort = serverPort;
        this.sc = sc;
        this.dis = dis;
        this.dos = dos;
        this.socket = socket;
        this.fileServer = fileServer;
        this.random = new Random();
    }

    public void runAutoTest() {
        try {
            // Read test configuration
            String line = sc.nextLine().trim();
            int numThreads = Integer.parseInt(line);
            System.out.println("Number of threads: " + numThreads);

            line = sc.nextLine().trim();
            int operationsPerThread = Integer.parseInt(line);
            System.out.println("Operations per thread: " + operationsPerThread);

            // Create an array to store songs info
            List<String[]> songs = new ArrayList<>();

            // Read all songs
            while (sc.hasNextLine()) {
                line = sc.nextLine().trim();
                if (line.isEmpty()) {
                    break; // Exit the loop when we hit empty line
                }
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                    continue;
                }

                String[] parts = line.split(",");
                if (parts.length == 2) {
                    songs.add(parts);
                } else {
                    System.out.println("Please provide valid input");
                }
            }

            // Start making random requests
            for (int i = 0; i < songs.size(); i++) {
                String[] song = songs.get(i);
                String name = song[0];
                String[] ipPort = song[1].split(":");
                String ip = ipPort[0];
                int port = Integer.parseInt(ipPort[1]);

                // Make a random request (get/put/delete)
                int operation = random.nextInt(3);
                String request = generateRequest(operation, name, ip, port);
                System.out.println("Executing: " + request);

                new RequestMaker(request, socket, dis, dos, fileServer).run();
                Thread.sleep(100); // Small delay between requests
            }

        } catch (Exception e) {
            System.err.println("Error in AutoTestClient: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private String generateRequest(int operation, String songName, String ip, int port) {
        switch (operation) {
            case 0: // get
                return String.format("get(\"%s\");", songName);
            case 1: // put
                return String.format("put(\"%s\", %s, %d);", songName, ip, port);
            default: // delete
                return String.format("delete(\"%s\", %s, %d);", songName, ip, port);
        }
    }
}