package br.com.kinesisapi.kinesis

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class KinesisApplication

fun main(args: Array<String>) {
	runApplication<KinesisApplication>(*args)
}
