#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <arpa/inet.h>
#include <sys/socket.h>
#include <netinet/in.h>

#define UDP_PORT 17830
#define TCP_PORT 17831
#define MAX_CLIENTS 8

float sensitivity = 1.0f;

void *udp_listener(void *arg) {
    int sock = *(int *)arg;
    char buf[2048];
    struct sockaddr_in client;
    socklen_t len = sizeof(client);
    
    while (1) {
        int n = recvfrom(sock, buf, sizeof(buf)-1, 0, (struct sockaddr*)&client, &len);
        if (n > 0) {
            buf[n] = 0;
            // Parse: LINKCTRL1|HELLO|name|port|deviceId|platform
            // We just need to keep discovery going
        }
    }
    return NULL;
}

void *tcp_handler(void *arg) {
    int client_sock = *(int *)arg;
    char buf[2048];
    
    while (1) {
        memset(buf, 0, sizeof(buf));
        int n = read(client_sock, buf, sizeof(buf)-1);
        if (n <= 0) break;
        
        // Parse protocol: type|payload
        char *pipe = strchr(buf, '|');
        if (!pipe) continue;
        
        char type = buf[0];
        
        if (type == 'T') { // Remote Tap
            // Format: T|xPct|yPct
            char *x_str = pipe+1;
            char *y_str = strchr(x_str, '|');
            if (y_str) {
                *y_str = 0;
                float x = atof(x_str) * 2.0f * sensitivity;
                float y = atof(y_str+1) * 2.0f * sensitivity;
                x = x > 1.0f ? 1.0f : (x < 0.0f ? 0.0f : x);
                y = y > 1.0f ? 1.0f : (y < 0.0f ? 0.0f : y);
                printf("[MOUSE] Move: %.1f%%, %.1f%% (sens: %.1fx)\n", x*100, y*100);
                // Here would be: send to X server, move cursor, etc.
            }
        }
    }
    close(client_sock);
    return NULL;
}

int main() {
    // UDP socket for discovery
    int udp_sock = socket(AF_INET, SOCK_DGRAM, 0);
    struct sockaddr_in addr;
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = INADDR_ANY;
    addr.sin_port = htons(UDP_PORT);
    bind(udp_sock, (struct sockaddr*)&addr, sizeof(addr));
    
    // TCP socket for connections
    int tcp_sock = socket(AF_INET, SOCK_STREAM, 0);
    addr.sin_port = htons(TCP_PORT);
    bind(tcp_sock, (struct sockaddr*)&addr, sizeof(addr));
    listen(tcp_sock, MAX_CLIENTS);
    
    printf("=== MousePad Linux Host ===\n");
    printf("UDP Discovery on port %d\n", UDP_PORT);
    printf("TCP Listening on port %d\n", TCP_PORT);
    printf("Sensitivity: %.1fx (change with env var or code)\n", sensitivity);
    printf("Press Ctrl+C to stop\n\n");
    
    // Start UDP listener thread
    pthread_t udp_thread;
    pthread_create(&udp_thread, NULL, udp_listener, &udp_sock);
    
    // Accept TCP connections
    while (1) {
        int client = accept(tcp_sock, NULL, NULL);
        pthread_t thread;
        pthread_create(&thread, NULL, tcp_handler, &client);
        pthread_detach(thread);
    }
    
    return 0;
}
