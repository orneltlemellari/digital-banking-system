create table if not exists clients(
  id uuid primary key,
  username varchar(32) unique not null,
  password_hash text not null
);
create table if not exists pockets(
  owner uuid references clients not null,
  name varchar(16) not null,
  cents bigint not null check(cents>=0),
  primary key(owner,name)
);
create table if not exists transfers(
  owner uuid not null,
  request_id uuid not null,
  debit varchar(16) not null,
  credit varchar(16) not null,
  cents bigint not null check(cents>0),
  created timestamptz not null default clock_timestamp(),
  primary key(owner, request_id),
  foreign key(owner,debit) references pockets(owner,name),
  foreign key(owner,credit) references pockets(owner,name),
  check(debit<>credit)
);
create index if not exists statement_idx on transfers(owner,created desc);
