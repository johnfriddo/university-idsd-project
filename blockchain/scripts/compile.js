// Compiles contracts/EnergyAnchor.sol with solc and writes the ABI and the bytecode to build/EnergyAnchor.json.
//
// The EVM version is fixed to "shanghai", the newest one Ganache 7.9 understands: the default of recent compilers
// produces instructions that Ganache rejects when the contract is deployed.

import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import solc from 'solc';

export const EVM_VERSION = 'shanghai';
const SOURCE = new URL('../contracts/EnergyAnchor.sol', import.meta.url);
const BUILD_DIR = new URL('../build/', import.meta.url);

/** Compiles the contract in memory and returns its ABI and bytecode. */
export function compileEnergyAnchor() {
  const input = {
    language: 'Solidity',
    sources: { 'EnergyAnchor.sol': { content: readFileSync(SOURCE, 'utf8') } },
    settings: {
      evmVersion: EVM_VERSION,
      optimizer: { enabled: true, runs: 200 },
      outputSelection: { '*': { '*': ['abi', 'evm.bytecode.object'] } },
    },
  };
  const output = JSON.parse(solc.compile(JSON.stringify(input)));
  const problems = output.errors ?? [];
  for (const problem of problems) {
    console.error(problem.formattedMessage);
  }
  if (problems.some((problem) => problem.severity === 'error')) {
    throw new Error('EnergyAnchor.sol does not compile');
  }
  const contract = output.contracts['EnergyAnchor.sol'].EnergyAnchor;
  return {
    contractName: 'EnergyAnchor',
    compiler: solc.version(),
    evmVersion: EVM_VERSION,
    abi: contract.abi,
    bytecode: '0x' + contract.evm.bytecode.object,
  };
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const artifact = compileEnergyAnchor();
  mkdirSync(BUILD_DIR, { recursive: true });
  writeFileSync(new URL('EnergyAnchor.json', BUILD_DIR), JSON.stringify(artifact, null, 2) + '\n');
  console.log(`Compiled EnergyAnchor with solc ${artifact.compiler} (EVM ${EVM_VERSION}): build/EnergyAnchor.json`);
}
