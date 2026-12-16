// Deploys the EnergyAnchor contract and writes the settings the server needs to ../data/blockchain.properties.
//
// Environment variables:
// - SOLAR_CHAIN_RPC_URL: address of the Ethereum node; by default the local Ganache (http://127.0.0.1:8545).
// - SOLAR_CHAIN_PRIVATE_KEY: key of the account that deploys and becomes the owner. Required on Sepolia, never
//   written to any file. On the local Ganache it defaults to its first deterministic account, whose key is public.
// - SOLAR_CHAIN_SERVER_ADDRESS (optional): another account to authorize, when the server anchors with an account
//   different from the owner's (Authorization pattern).
//
// The server reads data/blockchain.properties at startup, so after a deployment it needs no further setting on
// Ganache. The file always describes the last deployment: deploying on another network replaces it.

import { mkdirSync, writeFileSync } from 'node:fs';
import { Web3 } from 'web3';
import { compileEnergyAnchor } from './compile.js';

const GANACHE_URL = 'http://127.0.0.1:8545';
// First account of Ganache started with --wallet.deterministic: a well-known test key, worthless on real networks
const GANACHE_KEY = '0x4f3edf983ac636a65a842ce7c78d9aa706d3b113bce9c46f30d7d21715b23b1d';
const SEPOLIA_CHAIN_ID = 11155111n;

const rpcUrl = process.env.SOLAR_CHAIN_RPC_URL || GANACHE_URL;
const local = /^https?:\/\/(127\.0\.0\.1|localhost)(:\d+)?\/?$/.test(rpcUrl);
const privateKey = process.env.SOLAR_CHAIN_PRIVATE_KEY || (local ? GANACHE_KEY : undefined);
if (!privateKey) {
  console.error('Set SOLAR_CHAIN_PRIVATE_KEY: the key of the account that deploys the contract.');
  process.exit(1);
}

const web3 = new Web3(rpcUrl);
const account = web3.eth.accounts.wallet.add(privateKey)[0];
const chainId = await web3.eth.getChainId();
const balance = await web3.eth.getBalance(account.address);
console.log(`Network ${rpcUrl} (chain id ${chainId}), owner ${account.address}, ` +
    `balance ${web3.utils.fromWei(balance, 'ether')} ETH`);

const { abi, bytecode } = compileEnergyAnchor();
const deployment = new web3.eth.Contract(abi).deploy({ data: bytecode });
const gas = await deployment.estimateGas({ from: account.address });
const contract = await deployment.send({ from: account.address, gas: (gas * 12n) / 10n });
const address = contract.options.address;
console.log(`EnergyAnchor deployed at ${address}`);

const server = process.env.SOLAR_CHAIN_SERVER_ADDRESS;
if (server && server.toLowerCase() !== account.address.toLowerCase()) {
  await contract.methods.setAuthorization(server, true).send({ from: account.address, gas: 100_000 });
  console.log(`Authorized ${server} to anchor days`);
}

const lines = [
  `# Written by blockchain/scripts/deploy.js on ${new Date().toISOString()}`,
  `solar.blockchain.rpc-url=${rpcUrl}`,
  `solar.blockchain.contract-address=${address}`,
];
if (local && !process.env.SOLAR_CHAIN_PRIVATE_KEY) {
  lines.push('# Public test key of the first deterministic Ganache account', `solar.blockchain.private-key=${GANACHE_KEY}`);
}
mkdirSync(new URL('../../data/', import.meta.url), { recursive: true });
writeFileSync(new URL('../../data/blockchain.properties', import.meta.url), lines.join('\n') + '\n');
console.log('Settings written to data/blockchain.properties');
if (chainId === SEPOLIA_CHAIN_ID) {
  console.log(`On Etherscan: https://sepolia.etherscan.io/address/${address}`);
}
