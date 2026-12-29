package objCommunication;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;


public class Client {
    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("Usage: java EchoClient <host name> <port number>");
            System.err.println("host name is server IP address (e.g. 127.0.0.1) ");
            System.err.println("port is a positive number in the range 1025 to 65535\n");
            System.exit(1);
        }

        // Convert the arguments to ensure that they are valid
        String hostName = args[0];
        int portNumber = Integer.parseInt(args[1]);
        InetAddress ip = InetAddress.getByName(hostName);

        DatagramSocket clientSocket = null;
        BufferedReader stdIn = new BufferedReader(	new InputStreamReader(System.in));

        try {
            //Creates a datagramSocket and binds it to any available port on local machine
            clientSocket = new DatagramSocket();
        } catch (SocketException e) {
            System.err.println("the socket could not be opened, or the socket could not bind to the specified port " +
                    portNumber);
            System.exit(1);
        }

        //example student to send data about
        Student example = new Student(21, "Brian", "May");

        DatagramPacket DpReceive = null;

        String received = "";

        //trying to send student 'example':

        System.out.println("Sending Student...");
        byte buffer[] = example.serializeToBytes();

        System.out.println("Converted Student to bytes");
        DatagramPacket DpSend = new DatagramPacket(buffer, buffer.length, ip, portNumber);
            clientSocket.send(DpSend);

        System.out.println("Sent Student");

        buffer = new byte[256];

        DpReceive = new DatagramPacket(buffer, buffer.length);
        clientSocket.receive(DpReceive);
        received = new String(DpReceive.getData()).trim();

        System.out.println("Client recieved  "+ received);

        System.out.println("Exiting....");
        clientSocket.close();
    }


}
