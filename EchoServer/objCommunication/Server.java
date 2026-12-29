package objCommunication;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;

public class Server {
    public static void main(String[] args) throws IOException, ClassNotFoundException {

        // Check the arguments
        if (args.length != 1) {
            System.err.println("Usage: java EchoServer <port number>");
            System.err.println("port should be a number between 1025 and 65535\n");
            System.exit(1);
        }


        int portNumber = Integer.parseInt(args[0]);
        byte[] buffer = new byte[256];
        byte[] ackBuffer = new byte[256];
        DatagramPacket DpReceive = null;
        DatagramPacket DpAck = null;
        DatagramSocket serverSocket = null;
        Object received = null;

        try {
            //Creates a DatagramSocket and binds to the specified port on the local machine
            serverSocket = new DatagramSocket(portNumber);

        } catch (SocketException e) {
            System.out.println("Socket could not be opened, or the socket could not bind to the specified port " + portNumber);
            System.out.println(e.getMessage());
        }

        System.out.println("Waiting....");
        DpReceive = new DatagramPacket(buffer, buffer.length);
        serverSocket.receive(DpReceive);
        System.out.println("Data received, Deserializing....");
        received = Student.deserialize(DpReceive.getData());
        System.out.println("Student Deserialized");

        System.out.println(received);

        buffer = "ACK".getBytes(StandardCharsets.UTF_8);
        DpAck = new DatagramPacket(ackBuffer, ackBuffer.length, DpReceive.getAddress(), DpReceive.getPort());
        serverSocket.send(DpAck);
        System.out.println("ACK sent");
        System.out.println("exiting....");
        serverSocket.close();
        System.out.println("-----------------------------");

    }
}
