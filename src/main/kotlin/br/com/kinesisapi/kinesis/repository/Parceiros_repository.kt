package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Parceiros
import org.springframework.data.mongodb.repository.MongoRepository

interface Parceiros_repository: MongoRepository<Parceiros, String>