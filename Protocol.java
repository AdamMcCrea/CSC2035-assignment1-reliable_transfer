/*
 * Replace the following string of 0s with your student number
 * 230254129
 */

import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;

public class Protocol {

	static final String  NORMAL_MODE="nm"   ; // normal transfer mode: (for Part 1 and 2)
	static final String	 TIMEOUT_MODE ="wt"  ; // timeout transfer mode: (for Part 3)
	static final String	 GBN_MODE ="gbn"  ;    // GBN transfer mode: (for Part 4)
	static final int DEFAULT_TIMEOUT =10  ;     // default timeout in seconds (for Part 3)
	static final int DEFAULT_RETRIES =4  ;    // default number of consecutive retries (for Part 3)

	/*
	 * The following attributes control the execution of a transfer protocol and provide access to the 
	 * resources needed for a file transfer (such as the file to transfer, etc.)	   
	 * 
	 */ 

	private InetAddress ipAddress;      // the address of the server to transfer the file to. This should be a well-formed IP address.
	private int portNumber; 		    // the  port the server is listening on
	private DatagramSocket socket;     // The socket that the client bind to
	private String mode;               //mode of transfer normal/with timeout/GBN

	private File inputFile;           // The client-side input file to transfer  
	private String inputFileName;      // the name of the client-side input file for transfer to the server
	private String outputFileName ;    //the name of the output file to create on the server as a result of the file transfer
	private long fileSize;            // the size of the client-side input file  

	private Segment dataSeg   ;         // the protocol data segment for sending segments with payload read from the input file to the server 
	private Segment ackSeg  ;           //the protocol ack segment for receiving ACKs from the server
	private int maxPayload;				//The max payload size of the data segment
	private long remainingBytes;       //the number of bytes remaining to be transferred during execution of a transfer. This is set to the input file size at the start

	private int timeout;          //the timeout in seconds to use for the protocol with timeout (for Part 3)
	private int maxRetries;       //the maximum number of consecutive retries (retransmissions) to allow before exiting the client (for Part 3)(This is per segment)

	private int sentBytes;       //the accumulated total bytes transferred to the server as the result of a file transfer
	private float lossProb;      //the probability of corruption of a data segment during the transfer  (for Part 3)
	private int currRetry;       //the current number of consecutive retries (retransmissions) following a segment corruption (for Part 3)(This is per segment)
	private int totalSegments;   //the accumulated total number of ALL data segments transferred to the server as the result of a file transfer
	private int resentSegments;  //the accumulated total number of data segments resent to the server as a result of timeouts during a file transfer (for Part 3)

	/**************************************************************************************************************************************
	 **************************************************************************************************************************************
	 * For this assignment, you have to implement the following methods:
	 *		sendMetadata()
	 *      readData()
	 *      sendData()
	 *      receiveAck()
	 *      sendDataWithError()
	 *      sendFileWithTimeout()
	 *		sendFileWithGBN()
	 * Do not change any method signatures and do not change any other methods or code provided.
	 ***************************************************************************************************************************************
	 **************************************************************************************************************************************/
	/* 
	 * This method sends protocol metadata to the server.	
	 * Sending metadata starts a transfer by sending the following information to the server in the metadata object (defined in MetaData.java):
	 *      size - the size of the file to send 
	 *      name - the name of the file to create on the server
	 *      maxSegSize - The size of the payload of the data segment
	 * deal with error in sending
	 * output relevant information messages for the user to follow progress of the file transfer.
	 * This method does not set any of the attributes of the protocol.	  
	 */
	public void sendMetadata() throws IOException{
		//initializing metadata object and setting metadata attributes
		MetaData metaData = new MetaData();
		metaData.setName(this.outputFileName);
		metaData.setSize(fileSize);
		metaData.setMaxSegSize(maxPayload);

		byte buffer[] = new byte[256];

		//serializing metadata to bytes
		try (ByteArrayOutputStream byteOutStream = new ByteArrayOutputStream();
			 ObjectOutputStream objOutStream = new ObjectOutputStream(byteOutStream)) {
			objOutStream.writeObject(metaData);

			buffer = byteOutStream.toByteArray();
		}catch (IOException e){
			System.err.println("An IO error occurred: " + e.getMessage());
			socket.close();
			System.exit(1);
		}

		//creating datagram and sending metadata
		DatagramPacket DpSend = new DatagramPacket(buffer, buffer.length, this.ipAddress, this.portNumber);
		socket.send(DpSend);
		System.out.println("Metadata is sent (file name, size, payload size): ("+ metaData.getName() + ", " +
				metaData.getSize() + ", " + metaData.getMaxSegSize() + ")") ;

	}

	/*
	 * This method:
	 *  	read the next chunk of data from the file into the data segment (dataSeg) payload. 
	 *  	set the correct type of the data segment
	 *  	set the correct sequence number of the data segment.
	 *  	set the data segment's size field to the number of bytes read from the file
	 * This method DOES NOT:
	 * set the checksum of the data segment.
	 * The method returns -1 if this is the last data segment (no more data to be read) and 0 otherwise.
	 */
	public int readData() throws IOException {
		//setting type attribute for data segment
		dataSeg.setType(SegmentType.Data);

		//reading next segment by using remaining bytes attribute to find index of next data segment
		String contents = Files.readString(inputFile.toPath());
		String[] data = contents.split("");
		int index = (int) (fileSize - remainingBytes);
		StringBuilder payload = new StringBuilder();

		//iterating through data to find data for current segment
		for(int i = 0; i < this.maxPayload; i++){
			try{
				payload.append(data[index + i]);
			}catch (IndexOutOfBoundsException e){
				break;
			}

		}

		this.dataSeg.setPayLoad(payload.toString());

		//alternating sq between 0 and 1
		if(dataSeg.getSq() == 1){ dataSeg.setSq(0) ; }
		else if(dataSeg.getSq() == 0){ dataSeg.setSq(1) ;}

		//returning -1 if last data segment read, 0 if not, also setting segment size, also updating attributes
		if(this.remainingBytes > this.maxPayload){
			dataSeg.setSize(this.maxPayload);
			this.sentBytes += this.maxPayload;
			this.remainingBytes -= this.maxPayload;
			return 0;
		}
		else {
			dataSeg.setSize((int) this.remainingBytes);
			this.sentBytes += (int) this.remainingBytes;
			this.remainingBytes = 0;
			return -1;
		}

	}

	/* 
	 * This method sends the current data segment (dataSeg) to the server 
	 * This method:
	 * 		computes a checksum of the data and sets the data segment's checksum prior to sending. 
	 * output relevant information messages for the user to follow progress of the file transfer.
	 */
	public void sendData() throws IOException {
		//computing checksum and updating checksum value in dataseg
		dataSeg.setChecksum(checksum(dataSeg.getPayLoad(), false));

		System.out.println("SENDER: Sending segment: sq: " + dataSeg.getSq() + ", size: " + dataSeg.getSize() +
				", checksum: " + dataSeg.getChecksum() + ", contents: " + dataSeg.getPayLoad());

		//serializing segment
		byte[] buffer = new byte[256];

		//serializing metadata to bytes
		try (ByteArrayOutputStream byteOutStream = new ByteArrayOutputStream();
			 ObjectOutputStream objOutStream = new ObjectOutputStream(byteOutStream)) {
			objOutStream.writeObject(dataSeg);

			buffer = byteOutStream.toByteArray();
		}catch (IOException e){
			System.err.println("An IO error occurred: " + e.getMessage());
			socket.close();
			System.exit(1);
		}

		//creating datagram and sending bytes
		DatagramPacket DpSend = new DatagramPacket(buffer, buffer.length, this.ipAddress, this.portNumber);
		socket.send(DpSend);


		//incrementing n.o. sent segments after segment sent
		this.totalSegments ++;
	} 


	//Decide on the right place to :
	// *  	update the remaining bytes so that it records the remaining bytes to be read from the file after this segment is transferred. When all file bytes have been read, the remaining bytes will be zero
	// *    update the number of total sent segments
	// *    update the number of sent bytes


	/* 
	 * This method receives the current Ack segment (ackSeg) from the server 
	 * This method:
	 * 		needs to check whether the ack is as expected
	 * 		exit of the client on detection of an error in the received Ack
	 * return true if no error
	 * output relevant information messages for the user to follow progress of the file transfer.
	 */
	public boolean receiveAck(int expectedDataSq) throws IOException {
		//creating datagram and receiving ACK from server
		byte[] buffer = new byte[256];
		DatagramPacket DpReceive = new DatagramPacket(buffer, buffer.length);
		socket.receive(DpReceive);
		try (ByteArrayInputStream byteInStream = new ByteArrayInputStream(buffer);
			 ObjectInputStream objInStream = new ObjectInputStream(byteInStream)){
			ackSeg = (Segment) objInStream.readObject();
		} catch (IOException e) {
			System.err.println("An IO error occurred: " + e.getMessage());
			socket.close();
			System.exit(1);
        }catch (ClassNotFoundException e){
			System.err.println("A Class Not Found error occurred: " + e.getMessage());
			socket.close();
			System.exit(1);
		}


		//check whether ACK is as expected
		try{
			if(ackSeg.getSq() != expectedDataSq || ackSeg.getType() != SegmentType.Ack){
				throw new IllegalArgumentException();
			}
		}catch (IllegalArgumentException e){
			System.err.println("Ack is not as expected: " + e.getMessage());
			socket.close();
			System.exit(1);
		}
		System.out.println("SENDER: ACK sq = " + ackSeg.getSq() + " RECEIVED");
		System.out.println("--------------------------");

		//returning true if no error
		return true;
    }

	/* 
	 * This method sends the current data segment (dataSeg) to the server with errors
	 * This method:
	 * 	 	may  corrupt the checksum according to the loss probability specified if the transfer mode is with timeout (wt) 
	 * 		If the count of consecutive retries/retransmissions exceeds the maximum number of allowed retries, the method exits the client with an
	 * appropriate error message.
	 *	This method does not receive any segment from the server
	 * output relevant information messages for the user to follow progress of the file transfer.
	 */
	public void sendDataWithError() throws IOException {

		//checking if n.o. retires exceeds maximum
		if(this.currRetry > this.maxRetries){
			System.err.println("SENDER: MAX RETRIES REACHED: exiting client");
			socket.close();
			System.exit(1);
		}
		//computing checksum and checking if corruption occurs
		dataSeg.setChecksum(checksum(dataSeg.getPayLoad(), isCorrupted(lossProb)));

		System.out.println("SENDER: Sending segment: sq: " + dataSeg.getSq() + ", size: " + dataSeg.getSize() +
				", checksum: " + dataSeg.getChecksum() + ", contents: " + dataSeg.getPayLoad());

		//serializing segment
		byte buffer[] = new byte[256];

		//serializing metadata to bytes
		try (ByteArrayOutputStream byteOutStream = new ByteArrayOutputStream();
			 ObjectOutputStream objOutStream = new ObjectOutputStream(byteOutStream)) {
			objOutStream.writeObject(dataSeg);

			buffer = byteOutStream.toByteArray();
		}catch (IOException e){
			System.err.println("An IO error occurred: " + e.getMessage());
			socket.close();
			System.exit(1);
		}

		//creating datagram and sending segment
		DatagramPacket DpSend = new DatagramPacket(buffer, buffer.length, this.ipAddress, this.portNumber);
		socket.send(DpSend);

		//incrementing n.o. sent segments after segment sent
		this.totalSegments ++;
	} 

	/* 
	 * This method transfers the given file using the resources provided by the protocol structure.
	 *
	 * This method is similar to the sendFileNormal method except that it resends data segments if no ACK for a segment is received from the server. 
	 * This method:
	 *  simulates network corruption of some data segments by injecting corruption into segment checksums (using sendDataWithError() method).
	 *  will timeout waiting for an ACK for a corrupted segment and will resend the same data segment. 
	 *  updates attributes that record the progress of a file transfer. This includes the number of consecutive retries for each segment.
	 *
	 * output relevant information messages for the user to follow progress of the file transfer.
	 * after completing the file transfer, display total segments transferred and the total number of resent segments
	 * 
	 * relevant methods that need to be used include: readData(), sendDataWithError(), receiveAck().
	 */
	void sendFileWithTimeout() throws IOException 
	{
		//setting socket for timeout
		socket.setSoTimeout(this.timeout);

		boolean successful = false;

		//setting boolean flag to denote if ack received
		while (this.remainingBytes!=0) {
			readData();

			//if ACK not received within timeout period, resends segment
			while (!successful) {
				try {
					sendDataWithError();
					if (receiveAck(this.dataSeg.getSq())) successful = true;
				} catch (SocketTimeoutException e) {
					this.currRetry++;
					this.resentSegments++;
					System.out.println("SENDER: TIMEOUT ALERT: Re-sending the same segment again, current retry " + this.currRetry);
				}
			}
			//resetting retry num
			this.currRetry = 0;
			successful = false;

		}
		System.out.println("Total Segments "+ this.totalSegments );
		System.out.println("Re-sent Segments " + this.resentSegments);



	} 
	/*
	 *  transfer the given file using the resources provided by the protocol structure using GoBackN.
	 */
	void sendFileNormalGBN(int window) throws IOException
	{
		try{
			//calculating expected n.o. segments
			double remainingAcks =  Math.ceil( (double) this.remainingBytes / this.maxPayload);
			int remainingSegs = (int) remainingAcks;

			int expectedSq = 0;
			int newSq = 0;

			//declaring window and outstandingAck arrays
			Segment[] windowArray = new Segment[window];
			int[] outstandingAcks = new int[window];

			System.out.println("---------Sending Segments in the initial window---------");
			//filling window initially, setting new sq and sending segments
			for (int i = 0; i < windowArray.length; i++){
				if (remainingSegs != 0) {
					readData();
					dataSeg.setSq(newSq);

					//initializing new segment and setting values
					windowArray[i] = new Segment();
					windowArray[i].setSq(dataSeg.getSq());
					windowArray[i].setChecksum(dataSeg.getChecksum());
					windowArray[i].setSize(dataSeg.getSize());
					windowArray[i].setType(SegmentType.Data);
					windowArray[i].setPayLoad(dataSeg.getPayLoad());

					outstandingAcks[i] = newSq;
					newSq++;
					sendData();
					remainingSegs--;
				}

			}
			System.out.println("--------------------");
			System.out.println("SENDER: Waiting for an ACK and slide the window if the ACK number is correct");
			System.out.println("--------------------");
			/*
			* printing outstandingAcks, must use a for loop instead of toString() as if the window is not full, 0s will
			* be used to denote positions where no ACKs are required which may confuse users, dashes are used instead.
			*
			* This is not needed below as the program will only output oustandingAcks a 2nd time when the n.o. Segments
			* is greater than the window size, so dashes are not required
			*/
			System.out.println("SENDER: Current outstanding ACKs ");
			System.out.print("[");
			for (int i = 0; i < outstandingAcks.length; i++){
				if(windowArray[i] == null){
					if (i != outstandingAcks.length - 1) {
						System.out.print("-, ");
					}
					else {
						System.out.print("-]\n");
					}

				}
				else {
					if(i != outstandingAcks.length - 1){
						System.out.print(outstandingAcks[i] + ", ");
					}
					else {
						System.out.print(outstandingAcks[i] + "]\n");
					}

				}

			}

			//sending remaining data
			while (remainingAcks != 0){
				//if ack received, slide window and send new segments if data present
				if(receiveAck(expectedSq)){
					//iterating through window and sliding everything to left
					for(int i = 0; i < windowArray.length; i++){
						try{
							windowArray[i] = windowArray[i+1];
						}catch (IndexOutOfBoundsException e){
							windowArray[i] = null;
						}
					}
					//adding new data and sending it, if it is not the final segment
					if(remainingSegs != 0){
						System.out.println("Slide the window and send the next segment");
						readData();
						dataSeg.setSq(newSq);

						//initializing new segment and setting values
						windowArray[windowArray.length-1] = new Segment();
						windowArray[windowArray.length-1].setSq(dataSeg.getSq());
						windowArray[windowArray.length-1].setChecksum(dataSeg.getChecksum());
						windowArray[windowArray.length-1].setSize(dataSeg.getSize());
						windowArray[windowArray.length-1].setType(SegmentType.Data);
						windowArray[windowArray.length-1].setPayLoad(dataSeg.getPayLoad());

						sendData();

						//updating newSq:
						newSq++;
						if(newSq == window + 1){newSq = 0;}

						remainingSegs--;
					}
					//updating outstandingAcks and printing them if new segment sent
					if(!Arrays.stream(windowArray).toList().contains(null)){
						for(int i = 0; i < windowArray.length; i++){
							outstandingAcks[i] = windowArray[i].getSq();
						}
						System.out.println("--------------------");
						System.out.println("Current outstanding ACKs:\n" + Arrays.toString(outstandingAcks) +"\n");
					}
					//updating expectedSq and remainingAcks
					remainingAcks--;
					if(windowArray[0] != null){expectedSq = windowArray[0].getSq();}

				}

			}
			System.out.println("Total Segments "+ this.totalSegments );
		}
		//catching and handling exceptions
		catch (IllegalArgumentException e){
			System.err.println("window should be an Integer");
			socket.close();
			System.exit(1);
		}
	}	

	/*************************************************************************************************************************************
	 **************************************************************************************************************************************
	 **************************************************************************************************************************************
	These methods are implemented for you .. Do NOT Change them
	 **************************************************************************************************************************************
	 **************************************************************************************************************************************
	 **************************************************************************************************************************************/	 
	/* 
	 * This method initialises ALL the 19 attributes needed to allow the Protocol methods to work properly
	 */
	public void initProtocol(String hostName , String portNumber, String fileName, String outputFileName, String payloadSize, String mode) throws UnknownHostException, SocketException {
		this.portNumber = Integer.parseInt(portNumber);
		this.ipAddress = InetAddress.getByName(hostName);
		this.socket = new DatagramSocket();
		this.inputFile = checkFile(fileName);
		this.inputFileName = fileName;
		this.outputFileName =  outputFileName;
		this.fileSize       =this.inputFile.length();

		this.remainingBytes = this.fileSize;
		this.maxPayload = Integer.parseInt(payloadSize);
		this.mode = mode;
		this.dataSeg = new Segment();
		this.ackSeg = new Segment();

		this.timeout = DEFAULT_TIMEOUT;
		this.maxRetries = DEFAULT_RETRIES;

		this.sentBytes = 0;
		this.lossProb =0;
		this.totalSegments =0;
		this.resentSegments = 0;
		this.currRetry = 0;		
	}

	/* transfer the given file using the resources provided by the protocol
	 *      attributes, according to the normal file transfer without timeout
	 *      or retransmission (for part 2).
	 */
	public void sendFileNormal() throws IOException { 
		while (this.remainingBytes!=0) {
			readData(); 
			sendData();
			if(!receiveAck(this.dataSeg.getSq()))  System.exit(0);
		}
		System.out.println("Total Segments "+ this.totalSegments );  
	}

	/* calculate the segment checksum by adding the payload 
	 * Parameters:
	 * payload - the payload string
	 * corrupted - a boolean to indicate whether the checksum should be corrupted
	 *      to simulate a network error 
	 *
	 * Return:
	 * An integer value calculated from the payload of a segment
	 */
	public static int checksum(String payload, Boolean corrupted)
	{
		if (!corrupted)  
		{
			int i;

			int sum = 0;
			for (i = 0; i < payload.length(); i++)
				sum += (int)payload.charAt(i);
			return sum;
		}
		return 0;
	}

	/* used by Client.java to set the loss probability (for part 3)*/
	public void setLossProb(float loss) {
		this.lossProb = loss;
	}

	/* 
	 * returns true with the given probability 
	 * 
	 * The result can be passed to the checksum function to "corrupt" a 
	 * checksum with the given probability to simulate network errors in 
	 * file transfer.
	 *
	 */
	private static Boolean isCorrupted(float prob) {

		double randomValue = Math.random();  //0.0 to 99.9
		return randomValue <= prob;
	}

	/* check if the input file does exist before sending it */
	private static File checkFile(String fileName)
	{
		File file = new File(fileName);
		if(!file.exists()) {
			System.out.println("SENDER: File does not exists"); 
			System.out.println("SENDER: Exit .."); 
			System.exit(0);
		}
		return file;
	}
}
